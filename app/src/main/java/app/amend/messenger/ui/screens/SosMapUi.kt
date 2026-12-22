package app.amend.messenger.ui.screens

import app.amend.messenger.ui.theme.Brand

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.amend.messenger.data.AmendRepository
import app.amend.messenger.ui.Text
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.util.PressPattern
import app.amend.messenger.util.SosManager
import app.amend.messenger.util.SosPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

/** Route of the full-screen SOS map, opened from the red SOS button on the home screen. */
const val SOS_ROUTE = "amend:sos"

private val SosRedTop = Color(0xFFFF5A4E)
private val SosRedBottom = Color(0xFFE53935)
private val MeBlue = Color(0xFF2F7CF6)

/** The blue "you are here" dot: white ring, soft shadow. */
private fun meDot(context: Context): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val size = (30 * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0x33000000
    c.drawCircle(size / 2f, size / 2f + d, size / 2f - 2 * d, p)
    p.color = android.graphics.Color.WHITE
    c.drawCircle(size / 2f, size / 2f, size / 2f - 3 * d, p)
    p.color = 0xFF2F7CF6.toInt()
    c.drawCircle(size / 2f, size / 2f, size / 2f - 7 * d, p)
    return BitmapDrawable(context.resources, bmp)
}

/**
 * The SOS screen: a real, flat (2D) OpenStreetMap map of where you are, with a floating card at
 * the bottom: the big SOS button (press and hold, or tap 4 times) and the safety check-in timer.
 */
@Composable
fun SosMapScreen(repo: AmendRepository, onBack: () -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var refresh by remember { mutableIntStateOf(0) }
    var here by remember { mutableStateOf(SosManager.lastKnownLocation(context)) }
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val overlays = remember { arrayOfNulls<Any>(2) } // [Marker, Polygon]
    var centred by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val locationAsk = app.amend.messenger.ui.components.rememberLocationAsk()
    BackHandler { onBack() }

    LaunchedEffect(refresh) {
        if (!SosManager.hasLocationPermission(context)) {
            locationAsk.ask { locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
        }
        // the last known position, refreshed while the screen is open
        while (true) {
            SosManager.lastKnownLocation(context)?.let { here = it }
            delay(10_000)
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFFE8EDE9))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    isTilesScaledToDpi = true
                    isHorizontalMapRepetitionEnabled = false
                    isVerticalMapRepetitionEnabled = false
                    minZoomLevel = 3.0
                    controller.setZoom(if (here != null) 17.0 else 4.0)
                    controller.setCenter(here?.let { GeoPoint(it.lat, it.lon) } ?: GeoPoint(23.7, 90.4))
                    mapRef[0] = this
                }
            },
            update = { map ->
                val loc = here ?: return@AndroidView
                val point = GeoPoint(loc.lat, loc.lon)
                val circle = (overlays[1] as? Polygon) ?: Polygon(map).also {
                    it.fillPaint.color = 0x262F7CF6
                    it.outlinePaint.color = 0x662F7CF6
                    it.outlinePaint.strokeWidth = 2f
                    map.overlays.add(it)
                    overlays[1] = it
                }
                circle.setPoints(Polygon.pointsAsCircle(point, loc.accuracyM.coerceIn(5f, 1_000f).toDouble()))
                val dot = (overlays[0] as? Marker) ?: Marker(map).also {
                    it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    it.setInfoWindow(null)
                    it.icon = meDot(context)
                    it.setOnMarkerClickListener { _, _ -> true }
                    map.overlays.add(it)
                    overlays[0] = it
                }
                dot.position = point
                if (!centred) {
                    centred = true
                    map.controller.setZoom(17.0)
                    map.controller.setCenter(point)
                }
                map.invalidate()
            },
        )
        DisposableEffect(Unit) { onDispose { mapRef[0]?.onDetach(); mapRef[0] = null; overlays.fill(null) } }

        // top: back and SOS settings
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RoundMapButton(onClick = { haptics.tap(); onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color(0xFF1B1B1B))
            }
            RoundMapButton(onClick = { haptics.tap(); openSettings() }) {
                Icon(Icons.Rounded.Settings, contentDescription = "Safety & SOS", tint = Color(0xFF1B1B1B))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            RoundMapButton(onClick = {
                haptics.tap()
                val loc = SosManager.lastKnownLocation(context)
                if (loc == null) refresh++ else { here = loc; mapRef[0]?.controller?.animateTo(GeoPoint(loc.lat, loc.lon), 17.0, 600L) }
            }) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "My location", tint = MeBlue)
            }
            Text(
                "© OpenStreetMap contributors",
                fontSize = 9.sp, color = Color(0xFF333333),
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp).background(Color(0xCCFFFFFF)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
            SosCard(repo, tab = tab, onTab = { haptics.tick(); tab = it }, openSettings = openSettings)
        }
    }
}

@Composable
private fun RoundMapButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Color.White),
    ) { content() }
}

/** The floating card: [SOS | Check-in] switch, then the big button or the check-in timer. */
@Composable
private fun SosCard(repo: AmendRepository, tab: Int, onTab: (Int) -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val enabled = remember { SosPrefs(context).enabled }
    val conversations by repo.conversations.collectAsState()
    val contacts = remember(conversations) { repo.sosRecipients(SosPrefs(context).excluded).size }
    Column(
        Modifier.fillMaxWidth().shadow(18.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFAFFFFFF), Color(0xF5F2F5F7))))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // segmented switch
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0xFFE6E9EE)).padding(4.dp),
        ) {
            listOf("SOS", "Check-in").forEachIndexed { i, label ->
                val on = tab == i
                Box(
                    Modifier.weight(1f)
                        .then(if (on) Modifier.shadow(3.dp, RoundedCornerShape(50)) else Modifier)
                        .clip(RoundedCornerShape(50))
                        .background(if (on) Color.White else Color.Transparent)
                        .clickable { onTab(i) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        color = if (on && i == 0) SosRedBottom else if (on) Brand.moss else Color(0xFF5F6670),
                    )
                }
            }
        }
        if (tab == 0) {
            if (!enabled) {
                Text(
                    "SOS is off. Turn it on in Safety & SOS settings first.",
                    color = Color(0xFF5F6670), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge,
                )
                Button(onClick = openSettings, shape = RoundedCornerShape(16.dp)) { Text("Open settings") }
            } else {
                Text(
                    "Press and hold, or tap 4 times, to alert your SOS contacts.",
                    color = Color(0xFF5F6670), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge,
                )
                BigSosButton(onFire = { SosManager.trigger(context) })
                Text(
                    if (contacts == 0) "No SOS contacts yet: start a chat with someone you trust." else "Goes to $contacts SOS contacts",
                    color = Color(0xFF7A818B), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { SosManager.trigger(context, practice = true) }) {
                Text("Practice SOS (nothing is sent)", color = Color(0xFF5F6670))
            }
        } else {
            CheckInCard()
        }
    }
}

/** 180 dp red button: a ring fills while it's held (1.5 s); 4 quick taps work too. */
@Composable
private fun BigSosButton(onFire: () -> Unit) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val hold = remember { Animatable(0f) }
    val pattern = remember { PressPattern(presses = 4, windowMs = 3_000) }
    var taps by remember { mutableIntStateOf(0) }
    LaunchedEffect(taps) { if (taps > 0) { delay(3_000); taps = 0 } }
    val pulse = rememberInfiniteTransition(label = "sosPulse")
    val ring by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "ring")

    Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) {
        // soft pulse around the button
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(SosRedBottom.copy(alpha = 0.22f * (1 - ring)), radius = r * (0.82f + 0.18f * ring))
            if (hold.value > 0f) {
                drawArc(
                    Color(0xFFB71C1C), startAngle = -90f, sweepAngle = 360f * hold.value, useCenter = false,
                    topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width - 12.dp.toPx(), size.height - 12.dp.toPx()),
                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Box(
            Modifier.size(176.dp)
                .graphicsLayer { val s = 1f - 0.06f * hold.value; scaleX = s; scaleY = s }
                .shadow(14.dp, CircleShape).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(SosRedTop, SosRedBottom)))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            val job = scope.launch {
                                delay(150) // a quick tap is a tap, not the start of a hold
                                haptics.tick()
                                hold.animateTo(1f, tween(1_500, easing = LinearEasing))
                                haptics.heavy()
                                taps = 0
                                onFire()
                                hold.snapTo(0f)
                            }
                            tryAwaitRelease()
                            if (job.isActive) { job.cancel(); scope.launch { hold.animateTo(0f, tween(200)) } }
                        },
                        onTap = {
                            haptics.heavy()
                            if (pattern.press()) { taps = 0; onFire() } else taps = pattern.count()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = Color.White, modifier = Modifier.size(46.dp))
                Text("SOS", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp)
                if (taps > 0) {
                    Row(Modifier.padding(top = 2.dp)) {
                        repeat(4) { i ->
                            Box(
                                Modifier.padding(horizontal = 2.dp).size(7.dp).clip(CircleShape)
                                    .background(if (i < taps) Color.White else Color(0x66FFFFFF))
                            )
                        }
                    }
                }
            }
        }
    }
}
