package app.amend.messenger.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.amend.messenger.ui.theme.LocalEfficiency
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

// The amend mark (same construction as the launcher icon): a leaf that is also a speech bubble,
// split by a mending seam. Leaf units; the tip is at (2.618, 0).
private const val LEAF = "M2.6180,0.0000 A2.6180,2.6180 0 0 0 -0.3090,-0.9511 A1,1 0 0 0 -0.9511,-0.3090 Q-1.0438,-0.0237 -1.7200,0.3400 " +
    "Q-1.0623,-0.0333 -0.9511,0.3090 A1,1 0 0 0 -0.3090,0.9511 A2.6180,2.6180 0 0 0 2.6180,0.0000 Z"
private const val CLIP_TOP = "M-3,-5 L-3,0.3691 L2.0944,0 L5,0 L5,-5 Z"
private const val CLIP_BOTTOM = "M-3,5 L-3,0.5391 L2.0944,0 L5,0 L5,5 Z"

// amend's own colours: the opening never changes with themes or festivals
private val Night = Color(0xFF06140E)
private val LeafLight = Color(0xFF45D08A)
private val LeafDeep = Color(0xFF1C9A62)
private val Bark = Color(0xFF3B2A1E)
private val Canopy = listOf(Color(0xFF0E3524), Color(0xFF12442E), Color(0xFF175A3C), Color(0xFF1E6E49))

/**
 * The opening of amend. A tree stands in the corner; one leaf lets go, drifts down like a real
 * leaf and settles in the middle as the amend mark, its seam is stitched, and "amend" appears
 * with "by BFA Studio Oy" beneath. About 2.5 seconds (half with lighter animations) while amend
 * gets ready behind it. A tap skips it.
 */
@Composable
fun AppIntro(onDone: () -> Unit) {
    val quick = LocalEfficiency.current // Efficiency mode or lighter animations
    val fall = remember { Animatable(0f) }    // the leaf's journey, 0..1
    val stitch = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    val byline = remember { Animatable(0f) }
    val leave = remember { Animatable(0f) }   // 1: gone
    BackHandler { onDone() }

    LaunchedEffect(Unit) {
        val k = if (quick) 0.5f else 1f
        delay((250 * k).toLong()) // the tree is there first
        coroutineScope {
            launch { fall.animateTo(1f, tween((1300 * k).toInt(), easing = CubicBezierEasing(0.35f, 0f, 0.25f, 1f))) }
            launch { delay((1150 * k).toLong()); stitch.animateTo(1f, tween((450 * k).toInt(), easing = LinearEasing)) }
            launch { delay((1250 * k).toLong()); name.animateTo(1f, tween((500 * k).toInt(), easing = FastOutSlowInEasing)) }
            launch { delay((1500 * k).toLong()); byline.animateTo(1f, tween((450 * k).toInt())) }
        }
        delay((450 * k).toLong())
        leave.animateTo(1f, tween((380 * k).toInt(), easing = FastOutSlowInEasing))
        onDone()
    }

    val breeze by rememberInfiniteTransition(label = "breeze").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3_000, easing = LinearEasing), RepeatMode.Restart), label = "breezeTime",
    )
    val leaf = remember { PathParser().parsePathString(LEAF).toPath() }
    val clipTop = remember { PathParser().parsePathString(CLIP_TOP).toPath() }
    val clipBottom = remember { PathParser().parsePathString(CLIP_BOTTOM).toPath() }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - leave.value; scaleX = 1f + 0.06f * leave.value; scaleY = 1f + 0.06f * leave.value }
            .background(Night)
            .pointerInput(Unit) { detectTapGestures { onDone() } },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val sway = sin(breeze * 2 * PI.toFloat()) * 1.6f
            drawTree(w, h, sway)

            // where the leaf hangs on the tree, and where it settles
            val start = Offset(w * 0.34f, h * 0.27f)
            val end = Offset(w * 0.5f, h * 0.43f)
            val t = fall.value
            // it drifts side to side as it falls, rocking, and grows as it comes closer
            val drift = sin(t * PI.toFloat() * 2.4f) * w * 0.09f * (1 - t)
            val pos = Offset(start.x + (end.x - start.x) * t + drift, start.y + (end.y - start.y) * t)
            val rock = sin(t * PI.toFloat() * 3f) * 32f * (1 - t)
            val angle = 35f + (-45f - 35f) * t + rock
            val unit = minOf(w, h) * (0.024f + 0.056f * t)

            // a soft light gathers where it lands
            drawCircle(Brush.radialGradient(listOf(LeafLight.copy(alpha = 0.22f * t), Color.Transparent), end, minOf(w, h) * 0.42f), minOf(w, h) * 0.42f, end)
            translate(pos.x, pos.y) {
                rotate(angle, Offset.Zero) {
                    scale(unit, unit, Offset.Zero) {
                        translate(-0.45f, 0f) {
                            clipPath(clipTop) { drawPath(leaf, Brush.verticalGradient(listOf(LeafLight, Color(0xFF2BB673)), -1.2f, 0f)) }
                            clipPath(clipBottom) { drawPath(leaf, Brush.verticalGradient(listOf(LeafDeep, Color(0xFF0E6B41)), 0f, 1.2f)) }
                            // the mend: stitches sewn across the seam, one by one
                            val n = 5
                            for (i in 0 until n) {
                                val shown = (stitch.value * n - i).coerceIn(0f, 1f)
                                if (shown <= 0f) continue
                                val x = -0.6f + i * 0.5f
                                val y = 0.454f * (2.094f - x) / 5.094f // the middle of the seam
                                drawLine(
                                    Color.White.copy(alpha = 0.95f * shown), Offset(x - 0.05f, y - 0.2f * shown), Offset(x + 0.05f, y + 0.2f * shown),
                                    strokeWidth = 0.075f, cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                }
            }
        }
        Text(
            "amend",
            color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.align(Alignment.Center).padding(top = 230.dp)
                .graphicsLayer { alpha = name.value; translationY = (1 - name.value) * 18.dp.toPx() },
        )
        Text(
            "by BFA Studio Oy",
            color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, letterSpacing = 0.5.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp)
                .graphicsLayer { alpha = byline.value },
        )
    }
}

/** A tree in the top-left corner: a leaning trunk, a branch reaching in, a full dark-green crown. */
private fun DrawScope.drawTree(w: Float, h: Float, sway: Float) {
    val u = minOf(w, h)
    // trunk from the left edge, leaning in; one branch reaching towards the middle
    val trunk = Path().apply {
        moveTo(-u * 0.05f, h * 0.62f)
        quadraticTo(u * 0.06f, h * 0.42f, u * 0.10f, h * 0.20f)
    }
    drawPath(trunk, Bark, style = Stroke(u * 0.055f, cap = StrokeCap.Round))
    val branch = Path().apply {
        moveTo(u * 0.08f, h * 0.30f)
        quadraticTo(u * 0.22f, h * 0.25f, w * 0.33f, h * 0.255f)
    }
    drawPath(branch, Bark, style = Stroke(u * 0.022f, cap = StrokeCap.Round))
    // the crown: overlapping clusters, swaying a little in the breeze
    rotate(sway, Offset(u * 0.1f, h * 0.3f)) {
        val clusters = listOf(
            Triple(0.02f, 0.10f, 0.20f), Triple(0.16f, 0.06f, 0.17f), Triple(0.30f, 0.12f, 0.14f), Triple(-0.06f, 0.22f, 0.16f),
            Triple(0.12f, 0.17f, 0.16f), Triple(0.26f, 0.21f, 0.11f), Triple(0.38f, 0.19f, 0.08f), Triple(0.05f, 0.30f, 0.12f),
        )
        clusters.forEachIndexed { i, (cx, cy, r) ->
            val c = Offset(u * cx, h * cy)
            drawCircle(Canopy[i % Canopy.size], u * r, c)
            drawCircle(Color.White.copy(alpha = 0.035f), u * r * 0.6f, Offset(c.x - u * r * 0.25f, c.y - u * r * 0.3f))
        }
        // a few small leaves on the crown's edge, like the one that will fall
        listOf(0.42f to 0.15f, 0.36f to 0.27f, 0.20f to 0.32f, 0.47f to 0.23f).forEach { (lx, ly) ->
            drawCircle(Canopy[3], u * 0.018f, Offset(u * lx, h * ly))
        }
    }
}
