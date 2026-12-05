package app.amend.messenger.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import app.amend.messenger.ui.theme.AppThemes
import app.amend.messenger.ui.theme.Brand
import app.amend.messenger.ui.theme.LocalEfficiency
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The amend mark (same construction as the launcher icon): a leaf that is also a speech bubble,
// split by a mending seam. Leaf units; the tip is at (2.618, 0).
private const val LEAF = "M2.6180,0.0000 A2.6180,2.6180 0 0 0 -0.3090,-0.9511 A1,1 0 0 0 -0.9511,-0.3090 Q-1.0438,-0.0237 -1.7200,0.3400 " +
    "Q-1.0623,-0.0333 -0.9511,0.3090 A1,1 0 0 0 -0.3090,0.9511 A2.6180,2.6180 0 0 0 2.6180,0.0000 Z"
private const val CLIP_TOP = "M-3,-5 L-3,0.3691 L2.0944,0 L5,0 L5,-5 Z"
private const val CLIP_BOTTOM = "M-3,5 L-3,0.5391 L2.0944,0 L5,0 L5,5 Z"

/**
 * The opening of amend: the two halves of the leaf meet, the seam is stitched, the name appears
 * with "by BFA Studio Oy" beneath, and then it all lifts away. About two seconds (one with
 * lighter animations), while amend gets ready behind it. A tap skips it.
 */
@Composable
fun AppIntro(onDone: () -> Unit) {
    val quick = LocalEfficiency.current // Efficiency mode or lighter animations
    val halves = remember { Animatable(0f) }   // 0: apart, 1: together
    val stitch = remember { Animatable(0f) }   // the seam being sewn
    val glow = remember { Animatable(0f) }     // the ring that ripples out when they meet
    val name = remember { Animatable(0f) }
    val byline = remember { Animatable(0f) }
    val leave = remember { Animatable(0f) }    // 1: gone
    BackHandler { onDone() }

    LaunchedEffect(Unit) {
        val k = if (quick) 0.5f else 1f
        coroutineScope {
            launch { halves.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = if (quick) Spring.StiffnessMedium else 220f)) }
            launch { delay((380 * k).toLong()); glow.animateTo(1f, tween((900 * k).toInt(), easing = FastOutSlowInEasing)) }
            launch { delay((420 * k).toLong()); stitch.animateTo(1f, tween((520 * k).toInt(), easing = LinearEasing)) }
            launch { delay((620 * k).toLong()); name.animateTo(1f, tween((520 * k).toInt(), easing = FastOutSlowInEasing)) }
            launch { delay((900 * k).toLong()); byline.animateTo(1f, tween((480 * k).toInt())) }
        }
        delay((420 * k).toLong())
        leave.animateTo(1f, tween((360 * k).toInt(), easing = FastOutSlowInEasing))
        onDone()
    }

    val leaf = remember { PathParser().parsePathString(LEAF).toPath() }
    val clipTop = remember { PathParser().parsePathString(CLIP_TOP).toPath() }
    val clipBottom = remember { PathParser().parsePathString(CLIP_BOTTOM).toPath() }
    val theme = AppThemes.current
    val light = if (theme.isDefault) Color(0xFF45D08A) else theme.accentDark
    val deep = if (theme.isDefault) Color(0xFF1C9A62) else theme.accentLight

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - leave.value; scaleX = 1f + 0.08f * leave.value; scaleY = 1f + 0.08f * leave.value }
            .background(Brand.night)
            .pointerInput(Unit) { detectTapGestures { onDone() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(170.dp)) {
                val c = center
                val s = size.minDimension / 6.2f
                // a soft light behind the mark, and the ripple when the halves meet
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.28f * halves.value), Color.Transparent), c, size.minDimension * 0.6f), size.minDimension * 0.6f, c)
                if (glow.value in 0.001f..0.999f) {
                    drawCircle(light.copy(alpha = 0.5f * (1 - glow.value)), size.minDimension * (0.25f + 0.3f * glow.value), c, style = Stroke(2.dp.toPx()))
                }
                val apart = (1 - halves.value)
                translate(c.x - 0.3f * s, c.y + 0.25f * s) {
                    rotate(-45f, Offset.Zero) {
                        scale(s, s, Offset.Zero) {
                            // the top half comes down from above, the bottom half up from below
                            translate(0f, -1.6f * apart) {
                                clipPath(clipTop) { drawPath(leaf, Brush.verticalGradient(listOf(light, light.copy(alpha = 0.92f)), -1.2f, 0f)) }
                            }
                            translate(0f, 1.6f * apart) {
                                clipPath(clipBottom) { drawPath(leaf, Brush.verticalGradient(listOf(deep, deep.copy(alpha = 0.85f)), 0f, 1.2f)) }
                            }
                            // the mend: stitches across the seam, sewn one by one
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
            Spacer(Modifier.height(10.dp))
            Text(
                "amend",
                color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.graphicsLayer { alpha = name.value; translationY = (1 - name.value) * 18.dp.toPx() },
            )
        }
        Text(
            "by BFA Studio Oy",
            color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, letterSpacing = 0.5.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 36.dp)
                .graphicsLayer { alpha = byline.value },
        )
    }
}
