package app.amend.messenger.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.amend.messenger.data.EmergencyNumbers
import app.amend.messenger.data.Helplines
import app.amend.messenger.eco.Species
import app.amend.messenger.ui.Text
import app.amend.messenger.ui.components.drawTree
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.ui.theme.Brand
import app.amend.messenger.util.EcoWeather
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * "Feeling low?" in the You tab: people to talk to in your country, and two quiet games.
 * Nothing here is recorded or sent anywhere.
 */
@Composable
fun WellbeingContent() {
    val haptics = rememberHaptics()
    var game by remember { mutableStateOf<Int?>(null) }
    // after a game: "how are you feeling now?", and the helplines again if it's still hard
    var checkIn by remember { mutableStateOf(false) }
    var stillHard by remember { mutableStateOf(false) }
    var better by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "You don't have to carry this alone. Talking to someone can help, even a stranger who is there to listen.",
            style = MaterialTheme.typography.bodyMedium,
        )
        HelpList()

        Spacer(Modifier.height(4.dp))
        Text("A calm moment", style = MaterialTheme.typography.titleSmall)
        Text(
            "Two small games with nothing to win or lose. Go at your own pace.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GameTile("🌱", "Breathe with a tree", "Slow breaths grow a tree, one breath at a time.") { haptics.tap(); game = 1 }
        GameTile("🏞️", "Clear the river", "Lift litter out of the water and watch the river come back to life.") { haptics.tap(); game = 2 }
    }

    val finish = { game = null; checkIn = true }
    when (game) {
        1 -> GameDialog(onClose = finish) { BreathingTree(onClose = finish) }
        2 -> GameDialog(onClose = finish) { RiverClean(onClose = finish) }
    }

    if (checkIn) {
        AlertDialog(
            onDismissRequest = { checkIn = false },
            title = { Text("How are you feeling now?") },
            text = { Text("There's no wrong answer. Are you still having a hard time?") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { haptics.tap(); checkIn = false; stillHard = true }) { Text("Yes, it's still hard") }
                    TextButton(onClick = { haptics.tap(); checkIn = false; stillHard = true }) { Text("I'm not sure") }
                    TextButton(onClick = { haptics.success(); checkIn = false; better = true }) { Text("I feel a bit better") }
                }
            },
        )
    }
    if (stillHard) {
        AlertDialog(
            onDismissRequest = { stillHard = false },
            title = { Text("Thank you for telling me") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "It's okay to still feel this way. Please reach out to someone now: a helpline, or a person you trust. You deserve support.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    HelpList()
                }
            },
            confirmButton = { TextButton(onClick = { stillHard = false }) { Text("Close") } },
        )
    }
    if (better) {
        AlertDialog(
            onDismissRequest = { better = false },
            title = { Text("I'm glad 🌿") },
            text = {
                Text("Come back whenever you need a calm moment. If things get hard again, the helplines are always here in the You tab.")
            },
            confirmButton = { TextButton(onClick = { better = false }) { Text("Okay") } },
        )
    }
}

/** Emergency number first, then the country's helplines and Find A Helpline. */
@Composable
private fun HelpList() {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val country = remember { runCatching { EcoWeather.country(context) }.getOrNull()?.takeIf { it.isNotBlank() } }
    val emergency = remember(country) { EmergencyNumbers.forCountry(country) }
    val lines = remember(country) { Helplines.forCountry(country) }
    val countryName = remember(country) { Helplines.countryName(country) }

    fun dial(number: String) {
        haptics.tap()
        // opens the dialer with the number filled in: the call is the person's own choice
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun open(url: String) {
        haptics.tap()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // danger first, in plain words
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "If you might act on thoughts of ending your life, or you're in danger now, call emergency services.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Button(
                    onClick = { dial(emergency) }, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Call $emergency") }
            }
        }
        Text(if (countryName != null) "Support in $countryName" else "Support near you", style = MaterialTheme.typography.titleSmall)
        lines.forEach { h ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable { dial(h.dial) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.labelLarge)
                    Text(h.hours, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (h.text) Text("You can also send a text message", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("📞 " + h.shown, style = MaterialTheme.typography.labelLarge, color = Brand.leaf)
            }
        }
        OutlinedButton(onClick = { open(Helplines.directoryUrl(country)) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Text(if (lines.isEmpty()) "Find a free helpline near you" else "More helplines (Find A Helpline)")
        }
        Text(
            "Your country comes from your weather location, or your phone's network if that's off. Helplines answer in confidence; amend never sees who you call.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GameTile(emoji: String, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Brand.leaf.copy(alpha = 0.18f), Brand.leaf.copy(alpha = 0.06f))))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 30.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", fontSize = 24.sp, color = Brand.leaf)
    }
}

@Composable
private fun GameDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

// ---------------------------------------------------------------- game 1: breathe with a tree

private enum class Breath(val label: String, val millis: Int) {
    IN("Breathe in…", 4_000),
    HOLD("Hold", 2_000),
    OUT("Breathe out…", 6_000),
}

/**
 * A sapling in the evening sky. Every slow breath (in 4 s, hold 2 s, out 6 s) grows it a little;
 * after ten it is a full tree in bloom. A soft glow swells and shrinks with the breath.
 */
@Composable
private fun BreathingTree(onClose: () -> Unit) {
    val haptics = rememberHaptics()
    val species = remember { Species.flowering[Random.nextInt(Species.flowering.size)] }
    val seed = remember { Random.nextInt(1, 100_000) }
    val total = 10
    var breaths by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(Breath.IN) }
    var round by remember { mutableIntStateOf(0) }
    val glow = remember { Animatable(0.35f) }
    val growth = remember { Animatable(0.12f) }

    LaunchedEffect(round) {
        breaths = 0
        growth.snapTo(0.12f)
        delay(800)
        while (breaths < total) {
            phase = Breath.IN; haptics.tick()
            glow.animateTo(1f, tween(Breath.IN.millis, easing = FastOutSlowInEasing))
            phase = Breath.HOLD
            delay(Breath.HOLD.millis.toLong())
            phase = Breath.OUT; haptics.tick()
            glow.animateTo(0.35f, tween(Breath.OUT.millis, easing = FastOutSlowInEasing))
            breaths++
            growth.animateTo(0.12f + 0.88f * breaths / total, tween(900))
        }
        haptics.success()
    }
    val done = breaths >= total
    var sway by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { now -> sway = sin((now - start) / 2600f * 2f * PI.toFloat()) * 0.035f }
    }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0E1A33), Color(0xFF233A5E), Color(0xFF3D5A6B)))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ground = size.height * 0.78f
            val c = Offset(size.width / 2f, ground - size.height * 0.2f)
            // the breath: a soft light around the tree
            val r = size.minDimension * (0.22f + 0.2f * glow.value)
            drawCircle(Brush.radialGradient(listOf(Color(0x55B8F5D0), Color(0x00B8F5D0)), center = c, radius = r * 1.6f), r * 1.6f, c)
            drawCircle(Color(0x33DFFFEA), r, c, style = Stroke(2.dp.toPx()))
            // a few still stars
            for (i in 0 until 24) {
                val x = ((i * 73) % 100) / 100f * size.width
                val y = ((i * 37) % 100) / 100f * size.height * 0.45f
                drawCircle(Color.White.copy(alpha = 0.25f + 0.25f * ((i * 13) % 3)), 1.5f + (i % 2), Offset(x, y))
            }
            drawRect(
                Brush.verticalGradient(listOf(Color(0xFF2E6B4A), Color(0xFF173B2A)), startY = ground, endY = size.height),
                topLeft = Offset(0f, ground), size = androidx.compose.ui.geometry.Size(size.width, size.height - ground),
            )
            drawTree(species, growth.value, seed, Offset(size.width / 2f, ground + 4f), size.height * 0.42f, sway)
        }
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 28.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (done) "Your tree has grown." else phase.label,
                color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center,
                modifier = Modifier.scale(if (done) 1f else 0.92f + 0.08f * glow.value),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (done) "Take this calm with you. You can come back any time." else "Breath ${(breaths + 1).coerceAtMost(total)} of $total",
                color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (done) {
                Button(onClick = { round++ }, shape = RoundedCornerShape(18.dp)) { Text("Grow another") }
            }
            TextButton(onClick = onClose) { Text(if (done) "Done" else "Close", color = Color.White) }
        }
    }
}

// ---------------------------------------------------------------- game 2: clear the river

private class Litter(val id: Long, val emoji: String, val born: Long, val lane: Float, val speed: Float, val bob: Float)

private val LITTER = listOf("🧴", "🥤", "🛍️", "🥫", "📦", "🧃", "🪣", "👟")
private val LIFE = listOf("🐟", "🪷", "🐠", "🦆", "🐢", "🐸", "🦋", "🐟", "🪷", "🦢")

/**
 * A river with litter drifting by. Tap a piece to lift it out. Nothing is lost if one floats
 * away. Every few pieces the water clears a little and something comes back: a fish, a lotus,
 * a duck, a turtle…
 */
@Composable
private fun RiverClean(onClose: () -> Unit) {
    val haptics = rememberHaptics()
    val litter = remember { mutableStateListOf<Litter>() }
    var cleaned by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(0L) }
    var nextId by remember { mutableLongStateOf(0L) }
    val sparkles = remember { mutableStateListOf<Pair<Offset, Long>>() }
    // the river clears over 40 pieces
    val clear = remember { Animatable(0f) }
    LaunchedEffect(cleaned) { clear.animateTo((cleaned / 40f).coerceAtMost(1f), tween(1200, easing = LinearEasing)) }

    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        var lastSpawn = -10_000L
        while (true) {
            withFrameMillis { frame -> now = frame - start }
            // a new piece every couple of seconds, fewer as the river gets cleaner
            val gap = 1_800L + (cleaned * 40L).coerceAtMost(2_200L)
            if (now - lastSpawn > gap && litter.size < 7) {
                lastSpawn = now
                litter += Litter(nextId++, LITTER.random(), now, 0.18f + Random.nextFloat() * 0.64f, 0.035f + Random.nextFloat() * 0.025f, Random.nextFloat() * 6f)
            }
            // pieces that drift past the edge are simply gone: nothing is lost
            litter.removeAll { (now - it.born) * it.speed / 1000f > 1.15f }
            sparkles.removeAll { now - it.second > 700 }
        }
    }

    val water = lerp(Color(0xFF5B6B3F), Color(0xFF2F8FBF), clear.value)
    val waterDeep = lerp(Color(0xFF3F4A2C), Color(0xFF1C5F8A), clear.value)
    val message = when {
        cleaned == 0 -> "Tap the litter to lift it out of the river."
        cleaned < 5 -> "That's it. There's no hurry."
        cleaned < 15 -> "The water is starting to clear."
        cleaned < 30 -> "Life is coming back to the river."
        else -> "Look how clear it is now. Thank you for caring."
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF9ED9F0), Color(0xFFCDEFD8))))) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val top = h * 0.3f
        val bottom = h * 0.82f
        val density = LocalDensity.current
        Canvas(Modifier.fillMaxSize()) {
            // banks
            drawRect(Color(0xFF6FBF73), Offset(0f, top - h * 0.05f), androidx.compose.ui.geometry.Size(w, h * 0.06f))
            drawRect(Color(0xFF5DAA62), Offset(0f, bottom - h * 0.01f), androidx.compose.ui.geometry.Size(w, h - bottom))
            drawRect(Brush.verticalGradient(listOf(water, waterDeep), startY = top, endY = bottom), Offset(0f, top), androidx.compose.ui.geometry.Size(w, bottom - top))
            // gentle ripples drifting downstream
            for (i in 0 until 9) {
                val y = top + (bottom - top) * (i + 0.5f) / 9f
                val x = ((now / 30f + i * 137f) % (w + 200f)) - 100f
                drawLine(Color.White.copy(alpha = 0.12f + 0.15f * clear.value), Offset(x, y), Offset(x + 70f, y), strokeWidth = 3f)
            }
            sparkles.forEach { (p, t) ->
                val k = ((now - t) / 700f).coerceIn(0f, 1f)
                drawCircle(Color.White.copy(alpha = 0.7f * (1 - k)), 12f + 40f * k, p, style = Stroke(3f))
            }
        }
        // what has come back, resting in the water
        val life = (cleaned / 4).coerceAtMost(LIFE.size)
        for (i in 0 until life) {
            val x = ((i * 97 + 31) % 100) / 100f * (w - 80f) + 20f + sin((now / 1500f) + i) * 12f
            val y = top + (bottom - top) * (0.15f + ((i * 53) % 70) / 100f)
            Text(LIFE[i], fontSize = 26.sp, modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) })
        }
        // the litter: tap to lift it out
        litter.toList().forEach { l ->
            val t = (now - l.born) / 1000f
            val x = -60f + t * l.speed * (w + 120f)
            val y = top + (bottom - top) * l.lane + sin(t * 1.6f + l.bob) * 8f
            val sizePx = with(density) { 52.dp.toPx() }
            Box(
                Modifier.offset { IntOffset((x - sizePx / 2).roundToInt(), (y - sizePx / 2).roundToInt()) }
                    .size(52.dp).clip(RoundedCornerShape(26.dp))
                    .clickable {
                        if (litter.remove(l)) {
                            cleaned++
                            haptics.tick()
                            sparkles += Offset(x, y) to now
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Text(l.emoji, fontSize = 30.sp) }
        }
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 24.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Clear the river", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF14402C))
            Spacer(Modifier.height(4.dp))
            Text(message, fontSize = 14.sp, color = Color(0xFF1F4D38), textAlign = TextAlign.Center)
            if (cleaned > 0) Text("Pieces lifted out: $cleaned", fontSize = 12.sp, color = Color(0xFF2E5E47))
        }
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp)) {
            Text("Done", color = Color(0xFF14402C), fontSize = 16.sp)
        }
    }
}
