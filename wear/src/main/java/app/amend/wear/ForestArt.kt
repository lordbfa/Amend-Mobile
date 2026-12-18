package app.amend.wear

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.min
import kotlin.math.sin

/** A slow breeze, as on the phone: a small sway in radians. */
@Composable
private fun rememberSway(): Float {
    val t = rememberInfiniteTransition(label = "breeze")
    val phase by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(4200), RepeatMode.Restart), label = "phase")
    return sin(phase) * 0.04f
}

/**
 * The tree you're growing right now, the same species and shape as on your phone: a seed that
 * sprouts, becomes a sapling and then a full tree as the points for the next tree come in.
 */
@Composable
internal fun GrowingTree(progress: Float, growSeed: String?, treeIndex: Int, modifier: Modifier = Modifier) {
    val target = progress.coerceIn(0f, 1f)
    val anim = remember { Animatable(0f) }
    // grows up from where it was (from a seed the first time the screen opens)
    LaunchedEffect(target) { anim.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) }
    val sway = rememberSway()
    val tree = remember(growSeed) { WatchTree(growSeed) }
    Canvas(modifier) {
        val ground = size.height * 0.9f
        drawGround(ground)
        drawTree(tree.species, anim.value, 1000 + treeIndex, Offset(size.width / 2f, ground), size.height * 0.95f, sway)
    }
}

/** Your forest: the trees you have grown, as on your phone, with today's tree growing in front. */
@Composable
internal fun ForestScene(trees: Int, seeds: List<String>, growSeed: String?, growing: Float, modifier: Modifier = Modifier) {
    val target = growing.coerceIn(0f, 1f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) }
    val sway = rememberSway()
    val planted = remember(seeds, trees) {
        // newest trees last; an older phone sends no seeds, so those trees are drawn as oaks
        val shown = min(trees, MAX_SHOWN)
        List(shown) { i -> WatchTree(seeds.getOrNull(seeds.size - shown + i)) }
    }
    val growingTree = remember(growSeed) { WatchTree(growSeed) }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Amend.Sun.copy(alpha = 0.15f), radius = h * 0.16f, center = Offset(w * 0.8f, h * 0.2f))
        drawCircle(Amend.Sun.copy(alpha = 0.9f), radius = h * 0.08f, center = Offset(w * 0.8f, h * 0.2f))
        val ground = h * 0.84f
        drawBackHill(ground)
        // the planted trees in a row, then the growing one in front, a little larger
        val slots = planted.size + 1
        val spacing = (w * 0.9f) / slots
        planted.forEachIndexed { i, t ->
            val x = w * 0.05f + spacing * (i + 0.5f)
            // the phone's proportions: a tree about twice as tall as the gap between trees
            drawTree(t.species, 1f, t.drawSeed, Offset(x, ground + 2f), min(h * 0.55f, spacing * 1.9f), sway * (1f + (i % 3) * 0.2f))
        }
        drawGround(ground)
        drawTree(
            growingTree.species, anim.value, 1000 + trees,
            Offset(w * 0.05f + spacing * (slots - 0.5f), ground + 6f), min(h * 0.66f, spacing * 2.3f), sway,
        )
    }
}

private const val MAX_SHOWN = 5

/** The far hill, in the phone's forest colours (night version: the watch is always dark). */
private fun DrawScope.drawBackHill(ground: Float) {
    val back = Path().apply {
        moveTo(0f, ground - size.height * 0.08f)
        var x = 0f
        val step = size.width / 2f
        while (x < size.width) {
            quadraticTo(x + step / 2f, ground - size.height * 0.2f, x + step, ground - size.height * 0.08f)
            x += step
        }
        lineTo(size.width, size.height); lineTo(0f, size.height); close()
    }
    drawPath(back, Color(0xFF0B241A))
}

private fun DrawScope.drawGround(ground: Float) {
    drawRect(
        Brush.verticalGradient(listOf(Color(0xFF1E5A3A), Color(0xFF0F3324)), startY = ground, endY = size.height),
        topLeft = Offset(0f, ground),
        size = androidx.compose.ui.geometry.Size(size.width, size.height - ground),
    )
}
