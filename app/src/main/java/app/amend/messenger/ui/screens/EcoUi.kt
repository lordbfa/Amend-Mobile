package app.amend.messenger.ui.screens

import app.amend.messenger.ui.theme.Brand

import android.Manifest
import app.amend.messenger.ui.components.InfoTitle
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import app.amend.messenger.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.amend.messenger.core.json.Json
import app.amend.messenger.core.json.str
import app.amend.messenger.data.AlertLevel
import app.amend.messenger.data.AmendRepository
import app.amend.messenger.data.ChatMessage
import app.amend.messenger.data.EcoAlerts
import app.amend.messenger.data.EcoCategory
import app.amend.messenger.data.EcoReport
import app.amend.messenger.data.EcoReports
import app.amend.messenger.ui.components.GlassCard
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.util.EcoMap
import app.amend.messenger.util.EcoWeather
import app.amend.messenger.util.SosManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pseudo chat id that opens the full-screen eco map. */
const val ECO_MAP_ROUTE = "amend:ecomap"
const val ECO_MAP_PLANT_ROUTE = "amend:ecomap:plant"

// ======================================================================= remote images

private const val MAX_REPORT_PHOTO_BYTES = 8L * 1024 * 1024

private object ImageCache {
    val http by lazy { OkHttpClient.Builder().proxySelector(app.amend.messenger.net.TorProxy).build() }
    val cache = LruCache<String, ImageBitmap>(40)
}

/** Loads a public https image (report photos), scaled down, cached in memory. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    var img by remember(url) { mutableStateOf(url?.let { ImageCache.cache.get(it) }) }
    LaunchedEffect(url) {
        if (url == null || img != null) return@LaunchedEffect
        img = withContext(Dispatchers.IO) {
            runCatching {
                ImageCache.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val body = r.body ?: return@use null
                    // anyone can post a report: cap the download and decode it safely
                    if (!r.isSuccessful || body.contentLength() > MAX_REPORT_PHOTO_BYTES) return@use null
                    val bytes = body.byteStream().use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > MAX_REPORT_PHOTO_BYTES) return@use null
                        }
                        out.toByteArray()
                    } ?: return@use null
                    app.amend.messenger.util.AvatarImages.decodeBounded(bytes, 1080)?.asImageBitmap()
                }
            }.getOrNull()
        }?.also { ImageCache.cache.put(url, it) }
    }
    Box(modifier.background(Color(0x22000000)), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        else if (url != null) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
    }
}

/** Re-encodes a photo to JPEG ≤ 1280 px. This also drops all EXIF data (camera GPS, device…). */
private fun compressPhoto(context: Context, uri: Uri): ByteArray? = runCatching { compressPhotoOrThrow(context, uri) }.getOrNull()

private fun compressPhotoOrThrow(context: Context, uri: Uri): ByteArray? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > 2560) sample *= 2
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    // respect the camera's rotation flag, since we drop EXIF
    val rotation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees } ?: 0
    }.getOrDefault(0)
    val scale = minOf(1f, 1280f / maxOf(raw.width, raw.height))
    val m = android.graphics.Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
    val bmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    return ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 80, out); out.toByteArray() }
}

// ======================================================================= weather & air

@Composable
fun WeatherCard(repo: AmendRepository) {
    val context = LocalContext.current
    val snap by EcoWeather.state.collectAsStateWithLifecycle()
    val loading by EcoWeather.loading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(EcoWeather.hasLocationPermission(context)) }
    var alertsOn by remember { mutableStateOf(EcoWeather.alertsOn(context)) }
    var tellPeople by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        hasPermission = r.values.any { it }
        if (hasPermission) scope.launch { EcoWeather.refresh(context, force = true) }
    }
    val locationAsk = app.amend.messenger.ui.components.rememberLocationAsk()
    LaunchedEffect(hasPermission) {
        EcoWeather.restore(context)
        if (hasPermission) EcoWeather.refresh(context)
        EcoWeather.schedule(context)
    }
    val alerts = remember(snap) { snap?.let { EcoAlerts.alerts(it) }.orEmpty() }

    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Weather & air near you", style = MaterialTheme.typography.titleMedium)
                    snap?.place?.takeIf { it.isNotBlank() }?.let { Text("📍 $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { scope.launch { EcoWeather.refresh(context, force = true) } }) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
            }
            if (!hasPermission) {
                Text(
                    "Allow location to get heatwave, heavy-rain, river-flood, storm and air-quality alerts for where you are. Only your area (rounded to ~1 km) is sent to MET Norway and Open-Meteo.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { locationAsk.ask { launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) } }, shape = RoundedCornerShape(16.dp)) {
                    Text("Allow location")
                }
                return@Column
            }
            val s = snap
            if (s == null) {
                Text("Getting the forecast…", style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (emoji, words) = EcoAlerts.describe(s.weatherCode)
                Text(emoji, fontSize = 40.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.tempC?.let { "%.0f°C".format(Locale.US, it) } ?: "—", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        words + (s.feelsLikeC?.let { " · feels %.0f°".format(Locale.US, it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                s.usAqi?.let { aqi -> AqiBadge(aqi) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                s.rainTodayMm?.let { MiniStat("🌧️", "%.0f mm".format(Locale.US, it), "rain today") }
                s.maxGustKmh?.let { MiniStat("💨", "%.0f km/h".format(Locale.US, it), "gusts") }
                s.uvMax?.let { MiniStat("☀️", "%.0f".format(Locale.US, it), "UV max") }
                s.riverNow?.let { MiniStat("🏞️", "%.0f m³/s".format(Locale.US, it), "river") }
            }
            if (alerts.isEmpty()) {
                Text("No warnings for your area right now.", style = MaterialTheme.typography.bodyMedium, color = Brand.leaf)
            } else {
                alerts.forEach { AlertRow(it) }
                Button(
                    onClick = { tellPeople = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Tell my people I'm safe") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notify me about new warnings", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Switch(checked = alertsOn, onCheckedChange = { alertsOn = it; EcoWeather.setAlertsOn(context, it) })
            }
            Text(
                "Weather: MET Norway. Air and rivers: Open-Meteo.com (both CC BY 4.0). An early nudge — always follow official warnings (e.g. BMD, FFWC, FMI).",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (tellPeople) {
        TellPeopleDialog(repo, EcoAlerts.safeMessage(alerts, snap?.place ?: ""), onDismiss = { tellPeople = false })
    }
}

@Composable
private fun AqiBadge(aqi: Int) {
    val color = when {
        aqi <= 50 -> Brand.leaf
        aqi <= 100 -> Color(0xFFF9A825)
        aqi <= 150 -> Color(0xFFFF7043)
        aqi <= 200 -> Color(0xFFE53935)
        else -> Color(0xFF8E24AA)
    }
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("AQI $aqi", color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(EcoAlerts.aqiLabel(aqi), color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun MiniStat(emoji: String, value: String, label: String) {
    Column {
        Text("$emoji $value", style = MaterialTheme.typography.labelLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlertRow(a: app.amend.messenger.data.EcoAlert) {
    val color = when (a.level) { AlertLevel.DANGER -> Color(0xFFE53935); AlertLevel.WARNING -> Color(0xFFFF8F00); AlertLevel.INFO -> Color(0xFF1E88E5) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)).padding(10.dp)) {
        Text(a.emoji, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(a.title, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(a.advice, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Pick friends and send them one "I'm safe" message each. */
@Composable
private fun TellPeopleDialog(repo: AmendRepository, text: String, onDismiss: () -> Unit) {
    val conversations by repo.conversations.collectAsStateWithLifecycle()
    val friends = remember(conversations) {
        conversations.values.filter { repo.isAccepted(it.peer) && it.peer != repo.me }.sortedByDescending { it.messages.lastOrNull()?.createdAt ?: 0 }
    }
    val chosen = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(friends) { friends.forEach { chosen.putIfAbsent(it.peer, true) } }
    var message by remember { mutableStateOf(text) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tell your people you're safe") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(message, { message = it }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Spacer(Modifier.height(8.dp))
                if (friends.isEmpty()) Text("No chats yet.", style = MaterialTheme.typography.bodySmall)
                friends.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { chosen[c.peer] = chosen[c.peer] != true }) {
                        Checkbox(checked = chosen[c.peer] == true, onCheckedChange = { chosen[c.peer] = it })
                        Text(repo.displayName(c.peer))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.values.any { it } && message.isNotBlank(), onClick = {
                val to = chosen.filterValues { it }.keys.toList()
                haptics.success()
                scope.launch { to.forEach { runCatching { repo.sendText(it, message) } } }
                onDismiss()
            }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ======================================================================= eco map in the Forest tab

@Composable
fun EcoMapCard(onOpen: () -> Unit, onPlant: () -> Unit) {
    val context = LocalContext.current
    val reports by EcoMap.reports.collectAsStateWithLifecycle()
    val here = remember { SosManager.lastKnownLocation(context) }
    LaunchedEffect(here) { here?.let { EcoMap.loadAround(it.lat, it.lon) } }
    val nearby = remember(reports, here) {
        reports.values.filter { here == null || it.distanceKm(here.lat, here.lon) <= 25 }
    }
    val open = nearby.count { it.category.isProblem && !it.cleaned }
    val cleaned = nearby.count { it.cleaned }
    val trees = nearby.count { it.category == EcoCategory.PLANTED }
    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoTitle(
                "Community eco map",
                info = "Report plastic waste, garbage dumps, betel (paan) spit, polluted water, burning or trees cut down, step by step with a photo and the place. Neighbours check it, and when it's cleaned up everyone involved earns points.",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MiniStat("⚠️", "$open", "open nearby")
                MiniStat("🧹", "$cleaned", "cleaned")
                MiniStat("🌳", "$trees", "trees planted")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpen, shape = RoundedCornerShape(16.dp)) { Text("Open map") }
                OutlinedButton(onClick = onPlant, shape = RoundedCornerShape(16.dp)) { Text("I planted a tree") }
            }
        }
    }
}

// ======================================================================= full-screen map

private fun markerIcon(context: Context, category: EcoCategory, done: Boolean): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val size = (40 * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = if (done) 0xFF2BB673.toInt() else category.color.toInt()
    c.drawCircle(size / 2f, size / 2f, size / 2f - 2 * d, paint)
    paint.color = android.graphics.Color.WHITE
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.5f * d
    c.drawCircle(size / 2f, size / 2f, size / 2f - 2 * d, paint)
    paint.style = Paint.Style.FILL
    paint.textSize = 20 * d
    paint.textAlign = Paint.Align.CENTER
    val emoji = if (done) "🧹" else category.emoji
    c.drawText(emoji, size / 2f, size / 2f - (paint.descent() + paint.ascent()) / 2, paint)
    return BitmapDrawable(context.resources, bmp)
}

private enum class MapFilter(val label: String) { ALL("All"), OPEN("Open"), CLEANED("Cleaned"), TREES("Trees") }

@Composable
fun EcoMapScreen(repo: AmendRepository, startPlanting: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val reports by EcoMap.reports.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(MapFilter.ALL) }
    var selected by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf<EcoCategory?>(null) }
    // Before a report: the user puts a pin on the exact spot (move the map or tap the place)
    var picking by remember { mutableStateOf(if (startPlanting) EcoCategory.PLANTED else null) }
    var picked by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val pickingNow = remember { booleanArrayOf(false) }
    pickingNow[0] = picking != null
    val here = remember { SosManager.lastKnownLocation(context) }
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val markers = remember { mutableMapOf<String, Marker>() }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    val mapLocationAsk = app.amend.messenger.ui.components.rememberLocationAsk()
    LaunchedEffect(Unit) {
        if (here == null) { if (!SosManager.hasLocationPermission(context)) mapLocationAsk.ask { locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }
        else EcoMap.loadAround(here.lat, here.lon)
    }
    BackHandler { if (picking != null) picking = null else if (selected != null) selected = null else onBack() }

    val visible = remember(reports, filter) {
        reports.values.filter {
            when (filter) {
                MapFilter.ALL -> true
                MapFilter.OPEN -> it.category.isProblem && !it.cleaned
                MapFilter.CLEANED -> it.cleaned
                MapFilter.TREES -> it.category == EcoCategory.PLANTED
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    isTilesScaledToDpi = true
                    controller.setZoom(if (here != null) 14.0 else 4.0)
                    controller.setCenter(here?.let { GeoPoint(it.lat, it.lon) } ?: GeoPoint(23.7, 90.4))
                    // while placing the pin, a tap moves the map so the pin sits on the tapped spot
                    overlays.add(0, MapEventsOverlay(object : MapEventsReceiver {
                        override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                            if (!pickingNow[0]) return false
                            controller.animateTo(p)
                            return true
                        }
                        override fun longPressHelper(p: GeoPoint): Boolean = false
                    }))
                    mapRef[0] = this
                }
            },
            update = { map ->
                val keep = visible.map { it.address }.toSet()
                markers.keys.filter { it !in keep }.forEach { k -> markers.remove(k)?.let { map.overlays.remove(it) } }
                visible.forEach { r ->
                    val m = markers.getOrPut(r.address) {
                        Marker(map).also {
                            it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            it.setInfoWindow(null)
                            it.setOnMarkerClickListener { _, _ -> selected = r.address; true }
                            map.overlays.add(it)
                        }
                    }
                    m.position = GeoPoint(r.lat, r.lon)
                    m.icon = markerIcon(context, r.category, r.cleaned)
                    m.alpha = if (picking != null) 0.45f else 1f
                }
                map.invalidate()
            },
        )
        DisposableEffect(Unit) { onDispose { mapRef[0]?.onDetach(); mapRef[0] = null } }

        // top bar
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MapFilter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
            }
        }
        Text(
            "© OpenStreetMap contributors · reports are public",
            fontSize = 9.sp, color = Color(0xFF333333),
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().background(Color(0xCCFFFFFF)).padding(horizontal = 4.dp, vertical = 1.dp),
        )
        // my location + report buttons
        if (picking == null) Column(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(
                onClick = { SosManager.lastKnownLocation(context)?.let { mapRef[0]?.controller?.animateTo(GeoPoint(it.lat, it.lon)) } },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            ) { Icon(Icons.Rounded.MyLocation, contentDescription = "My location") }
            Row(
                Modifier.clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Brand.leafDeep, Brand.leaf)))
                    .clickable {
                        // eco map posts are public (photo + place): not for under-18s
                        if (app.amend.messenger.util.AgeCheck.shielded) {
                            android.widget.Toast.makeText(context, "Posting on the public map is off while the stranger shield (under 18) is on", android.widget.Toast.LENGTH_LONG).show()
                        } else { selected = null; picking = EcoCategory.TRASH }
                    }.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Report", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        picking?.let { cat ->
            PinPicker(
                onMyLocation = { SosManager.lastKnownLocation(context)?.let { mapRef[0]?.controller?.animateTo(GeoPoint(it.lat, it.lon), 18.0, 500L) } },
                onCancel = { picking = null },
                onUse = {
                    val c = mapRef[0]?.mapCenter
                    if (c != null) {
                        picked = c.latitude to c.longitude
                        picking = null
                        reporting = cat
                    }
                },
            )
        }

        // selected report
        val sel = selected?.let { reports[it] }
        AnimatedVisibility(sel != null, modifier = Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            sel?.let { ReportSheet(repo, it, onClose = { selected = null }) }
        }
    }

    reporting?.let { start ->
        NewReportDialog(
            repo = repo, initial = start,
            center = { picked },
            onDone = { reporting = null; picked = null },
        )
    }
}

/**
 * Placing a report: a pin stands in the middle of the map. Move the map, or tap the spot, until
 * the pin's tip is on the exact place, then confirm.
 */
@Composable
private fun BoxScope.PinPicker(onMyLocation: () -> Unit, onCancel: () -> Unit, onUse: () -> Unit) {
    val haptics = rememberHaptics()
    val drop = remember { Animatable(-40f) }
    LaunchedEffect(Unit) { drop.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
    // shadow under the tip, then the pin itself with its tip exactly on the map's centre
    Box(Modifier.align(Alignment.Center).size(width = 18.dp, height = 7.dp).clip(CircleShape).background(Color(0x55000000)))
    Icon(
        Icons.Rounded.LocationOn, contentDescription = null, tint = Color(0xFFE53935),
        modifier = Modifier.align(Alignment.Center).offset(y = (-22).dp + drop.value.dp).size(48.dp),
    )
    Text(
        "Move the map or tap the exact spot. The pin marks where it is.",
        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp, start = 16.dp, end = 16.dp)
            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
    )
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
        horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconButton(
            onClick = { haptics.tap(); onMyLocation() },
            modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
        ) { Icon(Icons.Rounded.MyLocation, contentDescription = "My location") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { haptics.tap(); onCancel() }, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(52.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface),
            ) { Text("Cancel") }
            Button(
                onClick = { haptics.success(); onUse() }, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(2f).height(52.dp),
            ) { Text("Use this spot", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ReportSheet(repo: AmendRepository, r: EcoReport, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var busy by remember { mutableStateOf(false) }
    val mine = r.author == repo.me
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp).clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.category.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        if (r.also.isNotEmpty()) {
            Text("Also seen: " + r.also.joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val tipContext = LocalContext.current
        val tip = remember(r.category) { app.amend.messenger.data.EcoRegions.forCountry(EcoWeather.country(tipContext)).tipFor(r.category) }
        if (tip != null && r.category.isProblem && !r.cleaned) {
            Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (r.imageUrl != null) RemoteImage(r.imageUrl, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)))
        if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodyMedium)
        Text(
            (if (mine) "You · " else repo.displayName(r.author) + " · ") +
                Instant.ofEpochSecond(r.createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) +
                " · ✅ ${r.verifiedBy.size}" + if (r.category.isProblem) " · 🧹 ${r.cleanedBy.size}" else "",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            r.cleaned -> Text("Cleaned up — thank you, everyone!", color = Brand.leaf, fontWeight = FontWeight.SemiBold)
            r.treeConfirmed -> Text("Confirmed real tree", color = Brand.leaf, fontWeight = FontWeight.SemiBold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!mine) {
                val iVerified = repo.me in r.verifiedBy
                Button(enabled = !busy && !iVerified, onClick = {
                    busy = true
                    scope.launch { if (EcoMap.react(r, EcoReports.VERIFY)) haptics.success(); busy = false }
                }, shape = RoundedCornerShape(16.dp)) { Text(if (iVerified) "Checked" else "It's real") }
                if (r.category.isProblem && !r.cleaned) {
                    OutlinedButton(enabled = !busy && repo.me !in r.cleanedBy, onClick = {
                        busy = true
                        scope.launch { if (EcoMap.react(r, EcoReports.CLEANED)) haptics.success(); busy = false }
                    }, shape = RoundedCornerShape(16.dp)) { Text("Cleaned") }
                }
            } else if (r.category.isProblem && !r.cleaned) {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch { if (EcoMap.markCleanedByAuthor(r)) haptics.success(); busy = false }
                }, shape = RoundedCornerShape(16.dp)) { Text("It's cleaned up") }
            }
            TextButton(onClick = {
                val uri = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", r.lat, r.lon, r.lat, r.lon))
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }) { Text("Directions") }
            if (!mine) {
                var reportingPost by remember { mutableStateOf(false) }
                TextButton(onClick = { reportingPost = true }) {
                    Text("Report", color = MaterialTheme.colorScheme.error)
                }
                if (reportingPost) {
                    ReportDialog(
                        what = "a public eco map post",
                        reportedKey = r.author,
                        evidence = null,
                        extraContext = "Post: ${r.address}\nNote: ${r.note.take(1000)}" + (r.imageUrl?.let { "\nPhoto: $it" } ?: ""),
                        onDismiss = { reportingPost = false },
                        onReported = { reportingPost = false; EcoMap.hide(r); haptics.heavy(); onClose() },
                    )
                }
            }
        }
    }
}

/**
 * New report, step by step: (1) what do you see — tick everything that applies, the first
 * one is the main problem; (2) a photo; (3) a short note and the place (the map's centre).
 * A planted tree skips step 1.
 */
@Composable
private fun NewReportDialog(repo: AmendRepository, initial: EcoCategory, center: () -> Pair<Double, Double>?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val planting = initial == EcoCategory.PLANTED
    // the local rubbish list, from the country of the weather location
    val region = remember { app.amend.messenger.data.EcoRegions.forCountry(EcoWeather.country(context)) }
    // problems picked, in the order they were ticked (the first is the main one)
    var picked by remember { mutableStateOf(emptyList<EcoCategory>()) }
    var step by remember { mutableStateOf(if (planting) 2 else 1) }
    var note by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askFriends by remember { mutableStateOf<EcoReport?>(null) }
    val photoFile = remember { File(context.cacheDir, "eco/photo.jpg").also { it.parentFile?.mkdirs() } }
    val photoUri = remember { FileProvider.getUriForFile(context, context.packageName + ".files", photoFile) }
    val category = if (planting) EcoCategory.PLANTED else picked.firstOrNull() ?: initial
    val firstStep = if (planting) 2 else 1

    fun take(uri: Uri) {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { compressPhoto(context, uri) }
            photo = bytes
            preview = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) take(photoUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { take(it) } }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) camera.launch(photoUri) }

    if (askFriends != null) {
        AskFriendsDialog(repo, askFriends!!, onDone = onDone)
        return
    }

    fun publish() {
        val c = center()
        if (c == null) { error = "Turn on location (or move the map) to set the place."; return }
        busy = true
        error = null
        scope.launch {
            val r = runCatching { EcoMap.submit(category, note.trim(), c.first, c.second, photo, also = picked.drop(1)) }
            busy = false
            val rep = r.getOrNull()
            when {
                rep == null -> error = r.exceptionOrNull()?.message ?: "No relay accepted the report — try again."
                rep.category == EcoCategory.PLANTED -> { haptics.success(); askFriends = rep }
                else -> { haptics.success(); onDone() }
            }
        }
    }

    val totalSteps = if (planting) 2 else 3
    val shownStep = step - firstStep + 1
    AlertDialog(
        onDismissRequest = { if (!busy) onDone() },
        title = {
            Column {
                Text(
                    "Step $shownStep of $totalSteps", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    when (step) {
                        1 -> "What do you see?"
                        2 -> if (planting) "A tree you planted" else "Add a photo"
                        else -> "Anything to add?"
                    },
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (step) {
                    1 -> {
                        Text(
                            "Tick everything you see here. The first one you tick is the main problem.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        region.items.map { it.category }.forEach { c ->
                            val on = c in picked
                            val main = picked.firstOrNull() == c
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .background(if (on) Color(c.color).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .clickable { haptics.tick(); picked = if (on) picked - c else picked + c }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(c.color)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.label, style = MaterialTheme.typography.titleSmall)
                                    val hint = region.hintFor(c)
                                    if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (main) Text("Main", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                                Checkbox(checked = on, onCheckedChange = { haptics.tick(); picked = if (on) picked - c else picked + c })
                            }
                        }
                    }
                    2 -> {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(16.dp)).background(Color(0x22000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val p = preview
                            if (p != null) Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Text(if (planting) "Add a photo of the tree" else "A photo helps others find and check it", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) camera.launch(photoUri)
                                else cameraPermission.launch(Manifest.permission.CAMERA)
                            }, shape = RoundedCornerShape(14.dp)) { Text("Camera") }
                            OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, shape = RoundedCornerShape(14.dp)) { Text("Gallery") }
                        }
                        if (!planting) Text("Optional, but reports with a photo are easier to verify.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        if (!planting && picked.isNotEmpty()) {
                            Text(picked.joinToString(" · ") { it.label }, style = MaterialTheme.typography.titleSmall)
                            region.tipFor(picked.first())?.let { tip ->
                                Text(
                                    tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(10.dp),
                                )
                            }
                        }
                        OutlinedTextField(
                            note, { if (it.length <= 300) note = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                            label = { Text(if (planting) "What tree? (e.g. mango sapling)" else "A short note (optional)") },
                        )
                        Text(
                            "The place is the centre of the map behind this window. Close it and move the map first if needed. " +
                                "Reports are public: everyone can see the photo and the place.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            val last = step == 3 || (planting && step == 2)
            val canGo = when (step) {
                1 -> picked.isNotEmpty()
                2 -> !planting || photo != null
                else -> true
            }
            TextButton(enabled = !busy && canGo, onClick = {
                if (planting && step == 2) publish()
                else if (step < 3) step++
                else publish()
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(if (last) "Publish" else "Next")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (step > firstStep) step-- else onDone() }) {
                Text(if (step > firstStep) "Back" else "Cancel")
            }
        },
    )
}

/** After planting: ask friends to check the tree (sends them a chat card). */
@Composable
private fun AskFriendsDialog(repo: AmendRepository, report: EcoReport, onDone: () -> Unit) {
    val conversations by repo.conversations.collectAsStateWithLifecycle()
    val friends = remember(conversations) { conversations.values.filter { repo.isAccepted(it.peer) && it.peer != repo.me } }
    val chosen = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Tree added! Ask friends to check it") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Two checks confirm it. Friends nearby can also find it on the map.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                friends.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { chosen[c.peer] = chosen[c.peer] != true }) {
                        Checkbox(checked = chosen[c.peer] == true, onCheckedChange = { chosen[c.peer] = it })
                        Text(repo.displayName(c.peer))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.values.any { it }, onClick = {
                val to = chosen.filterValues { it }.keys.toList()
                scope.launch { to.forEach { runCatching { repo.sendTreeProof(it, report) } } }
                onDone()
            }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Later") } },
    )
}

// ======================================================================= tree proof in chat

/** A friend's "I planted a tree" card: photo, place and a Verify button. */
@Composable
fun EcoProofContent(repo: AmendRepository, message: ChatMessage, textColor: Color) {
    val info = remember(message.extra) { runCatching { Json.parseObject(message.extra ?: "") }.getOrNull() }
    val address = info?.str("a")
    val image = info?.str("image")
    LaunchedEffect(address) { address?.let { EcoMap.watch(it) } }
    val reports by EcoMap.reports.collectAsStateWithLifecycle()
    val report = address?.let { reports[it] }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RemoteImage(report?.imageUrl ?: image, Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)))
        Text(message.text, color = textColor, style = MaterialTheme.typography.bodyMedium)
        val checks = report?.verifiedBy?.size ?: 0
        Text(
            if (report?.treeConfirmed == true) "Confirmed real tree" else "✅ $checks/${EcoReports.CONFIRMATIONS} checks",
            color = textColor.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium,
        )
        if (!message.fromMe && report != null) {
            val done = repo.me in report.verifiedBy
            Text(
                if (done) "You verified it" else "Verify this tree",
                color = textColor, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(textColor.copy(alpha = 0.15f))
                    .clickable(enabled = !done && !busy) {
                        busy = true
                        scope.launch { if (EcoMap.react(report, EcoReports.VERIFY)) haptics.success(); busy = false }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

