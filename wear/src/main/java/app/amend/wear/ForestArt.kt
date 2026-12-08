package app.amend.wear

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.min

/**
 * The tree you're growing right now, drawn the way amend draws it: a seed that sprouts,
 * becomes a sapling and then a full tree as the points for the next tree come in.
 */
@Composable
internal fun GrowingTree(progress: Float, modifier: Modifier = Modifier) {
    val target = progress.coerceIn(0f, 1f)
    val anim = remember { Animatable(target) }
    LaunchedEffect(target) { anim.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val ground = size.height * 0.86f
        drawHill(ground, Amend.HillLight)
        drawTree(Offset(size.width / 2f, ground), size.height * 0.72f, anim.value)
    }
}

/** Your forest: every tree you have grown, standing on amend's hills, with today's sapling in front. */
@Composable
internal fun ForestScene(trees: Int, growing: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Amend.Sun.copy(alpha = 0.9f), radius = h * 0.08f, center = Offset(w * 0.78f, h * 0.2f))
        drawCircle(Amend.Sun.copy(alpha = 0.15f), radius = h * 0.16f, center = Offset(w * 0.78f, h * 0.2f))
        // back row on the far hill, front row on the near hill
        val back = h * 0.66f
        val front = h * 0.86f
        drawHill(back, Amend.Hill)
        val shown = min(trees, MAX_SHOWN)
        val backCount = shown / 2
        val frontCount = shown - backCount
        repeat(backCount) { i ->
            val x = w * (0.12f + 0.76f * (i + 0.5f) / backCount)
            drawTree(Offset(x, back), h * 0.28f, 1f, faded = true)
        }
        drawHill(front, Amend.HillLight)
        repeat(frontCount) { i ->
            val x = w * (0.08f + 0.84f * (i + 0.5f) / (frontCount + 1))
            drawTree(Offset(x, front), h * 0.38f, 1f)
        }
        drawTree(Offset(w * (0.08f + 0.84f * (frontCount + 0.5f) / (frontCount + 1)), front), h * 0.38f, growing.coerceIn(0f, 1f))
    }
}

private const val MAX_SHOWN = 14

private fun DrawScope.drawHill(top: Float, color: Color) {
    val path = Path().apply {
        moveTo(0f, top + size.height * 0.04f)
        quadraticBezierTo(size.width / 2f, top - size.height * 0.06f, size.width, top + size.height * 0.04f)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(path, color)
}

/** One tree whose roots sit at [base]; [p] 0..1 is how far it has grown. */
private fun DrawScope.drawTree(base: Offset, fullHeight: Float, p: Float, faded: Boolean = false) {
    val a = if (faded) 0.75f else 1f
    if (p < 0.12f) {
        // a seed with its first two leaves
        val s = fullHeight * 0.12f
        drawLine(Amend.Leaf.copy(alpha = a), base, Offset(base.x, base.y - s), strokeWidth = s * 0.18f)
        drawOval(Amend.Green.copy(alpha = a), Offset(base.x - s * 0.9f, base.y - s * 1.25f), Size(s * 0.9f, s * 0.5f))
        drawOval(Amend.Mint.copy(alpha = a), Offset(base.x, base.y - s * 1.4f), Size(s * 0.9f, s * 0.5f))
        return
    }
    val grow = 0.35f + 0.65f * p
    val h = fullHeight * grow
    val trunkW = h * 0.09f
    val trunkH = h * 0.42f
    drawRoundRect(
        Amend.Trunk.copy(alpha = a),
        topLeft = Offset(base.x - trunkW / 2f, base.y - trunkH),
        size = Size(trunkW, trunkH),
        cornerRadius = CornerRadius(trunkW / 2f),
    )
    val r = h * 0.28f
    val c = Offset(base.x, base.y - trunkH - r * 0.55f)
    val canopy = Brush.verticalGradient(
        listOf(Amend.Mint.copy(alpha = a), Amend.Green.copy(alpha = a), Amend.Leaf.copy(alpha = a)),
        startY = c.y - r * 1.4f, endY = c.y + r,
    )
    drawCircle(canopy, radius = r, center = c)
    if (p > 0.45f) {
        drawCircle(canopy, radius = r * 0.78f, center = Offset(c.x - r * 0.62f, c.y + r * 0.25f))
        drawCircle(canopy, radius = r * 0.78f, center = Offset(c.x + r * 0.62f, c.y + r * 0.25f))
    }
    if (p > 0.8f) {
        drawCircle(canopy, radius = r * 0.7f, center = Offset(c.x, c.y - r * 0.75f))
    }
}
