package app.amend.messenger.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.amend.messenger.ui.theme.Ambience
import app.amend.messenger.ui.theme.AppThemes
import app.amend.messenger.ui.theme.BubbleStyle
import app.amend.messenger.ui.theme.Garland
import app.amend.messenger.ui.theme.LocalDark
import app.amend.messenger.ui.theme.LocalEfficiency
import app.amend.messenger.ui.theme.Pattern
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================ shapes

/** The message bubble for the current theme. [mine]: the tail sits on the right. */
fun themeBubbleShape(mine: Boolean): Shape {
    fun round(top: Int, tail: Int, other: Int) = RoundedCornerShape(
        topStart = top.dp, topEnd = top.dp,
        bottomStart = if (mine) other.dp else tail.dp, bottomEnd = if (mine) tail.dp else other.dp,
    )
    return when (AppThemes.current.look.bubble) {
        BubbleStyle.ROUND -> round(22, 6, 22)
        BubbleStyle.PILL -> round(26, 10, 26)
        BubbleStyle.SHARP -> round(4, 0, 4)
        // a leaf: two opposite corners round, the other two pointed
        BubbleStyle.LEAF -> if (mine) RoundedCornerShape(topStart = 4.dp, topEnd = 24.dp, bottomEnd = 4.dp, bottomStart = 24.dp)
        else RoundedCornerShape(topStart = 24.dp, topEnd = 4.dp, bottomEnd = 24.dp, bottomStart = 4.dp)
        // an arch, like a doorway
        BubbleStyle.ARCH -> round(26, 2, 8)
        BubbleStyle.PETAL -> round(28, 12, 28)
        BubbleStyle.TAG -> CutCornerShape(
            topStart = 10.dp, topEnd = 10.dp,
            bottomStart = if (mine) 10.dp else 0.dp, bottomEnd = if (mine) 0.dp else 10.dp,
        )
    }
}

// ============================================================================ little drawings

private fun star(points: Int, outer: Float, inner: Float, c: Offset): Path = Path().apply {
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) outer else inner
        val a = -PI / 2 + i * PI / points
        val x = c.x + (r * cos(a)).toFloat(); val y = c.y + (r * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun heart(c: Offset, s: Float): Path = Path().apply {
    moveTo(c.x, c.y + s * 0.9f)
    cubicTo(c.x - s * 1.4f, c.y - s * 0.1f, c.x - s * 0.7f, c.y - s * 1.1f, c.x, c.y - s * 0.35f)
    cubicTo(c.x + s * 0.7f, c.y - s * 1.1f, c.x + s * 1.4f, c.y - s * 0.1f, c.x, c.y + s * 0.9f)
    close()
}

private fun leafPath(c: Offset, s: Float): Path = Path().apply {
    moveTo(c.x, c.y - s)
    quadraticTo(c.x + s * 0.9f, c.y, c.x, c.y + s)
    quadraticTo(c.x - s * 0.9f, c.y, c.x, c.y - s)
    close()
}

/** A simple maple leaf. */
private fun maple(c: Offset, s: Float): Path {
    val pts = listOf(0f to -1f, 0.25f to -0.45f, 0.75f to -0.7f, 0.55f to -0.15f, 1f to 0.05f, 0.45f to 0.3f, 0.5f to 0.65f, 0.08f to 0.45f, 0f to 1f,
        -0.08f to 0.45f, -0.5f to 0.65f, -0.45f to 0.3f, -1f to 0.05f, -0.55f to -0.15f, -0.75f to -0.7f, -0.25f to -0.45f)
    return Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(c.x + x * s, c.y + y * s) else lineTo(c.x + x * s, c.y + y * s) }
        close()
    }
}

private fun crescent(c: Offset, r: Float): Path {
    val a = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val b = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.42f, c.y - r * 0.18f), r * 0.86f)) }
    return Path().apply { op(a, b, PathOperation.Difference) }
}

private fun DrawScope.snowflake(c: Offset, r: Float, color: Color, w: Float) {
    for (i in 0 until 6) {
        val a = i * PI / 3
        val e = Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
        drawLine(color, c, e, w, StrokeCap.Round)
        val m = Offset(c.x + (r * 0.55f * cos(a)).toFloat(), c.y + (r * 0.55f * sin(a)).toFloat())
        for (d in listOf(-0.6, 0.6)) {
            val b = a + d
            drawLine(color, m, Offset(m.x + (r * 0.3f * cos(b)).toFloat(), m.y + (r * 0.3f * sin(b)).toFloat()), w, StrokeCap.Round)
        }
    }
}

private fun DrawScope.sparkle(c: Offset, r: Float, color: Color) {
    drawPath(star(4, r, r * 0.28f, c), color)
}

private fun DrawScope.lantern(c: Offset, s: Float, body: Color, glow: Color) {
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent), c, s * 2.6f), s * 2.6f, c)
    // cap, body with ribs, bottom
    drawRoundRect(body, Offset(c.x - s * 0.45f, c.y - s * 1.15f), Size(s * 0.9f, s * 0.25f), androidx.compose.ui.geometry.CornerRadius(s * 0.1f))
    drawRoundRect(glow, Offset(c.x - s * 0.62f, c.y - s * 0.9f), Size(s * 1.24f, s * 1.7f), androidx.compose.ui.geometry.CornerRadius(s * 0.55f))
    drawLine(body, Offset(c.x, c.y - s * 0.9f), Offset(c.x, c.y + s * 0.8f), s * 0.08f)
    drawLine(body, Offset(c.x - s * 0.32f, c.y - s * 0.85f), Offset(c.x - s * 0.32f, c.y + s * 0.75f), s * 0.06f)
    drawLine(body, Offset(c.x + s * 0.32f, c.y - s * 0.85f), Offset(c.x + s * 0.32f, c.y + s * 0.75f), s * 0.06f)
    drawRoundRect(body, Offset(c.x - s * 0.35f, c.y + s * 0.8f), Size(s * 0.7f, s * 0.22f), androidx.compose.ui.geometry.CornerRadius(s * 0.1f))
}

private fun DrawScope.pumpkin(c: Offset, s: Float, face: Boolean) {
    val orange = Color(0xFFFF7A1A); val deep = Color(0xFFD9540B)
    drawOval(deep, Offset(c.x - s * 1.1f, c.y - s * 0.75f), Size(s * 1.2f, s * 1.5f))
    drawOval(deep, Offset(c.x - s * 0.1f, c.y - s * 0.75f), Size(s * 1.2f, s * 1.5f))
    drawOval(orange, Offset(c.x - s * 0.6f, c.y - s * 0.8f), Size(s * 1.2f, s * 1.6f))
    drawRoundRect(Color(0xFF4E7A2F), Offset(c.x - s * 0.1f, c.y - s * 1.1f), Size(s * 0.2f, s * 0.4f))
    if (face) {
        val glow = Color(0xFFFFE08A)
        drawPath(star(3, s * 0.2f, s * 0.2f, Offset(c.x - s * 0.35f, c.y - s * 0.15f)), glow)
        drawPath(star(3, s * 0.2f, s * 0.2f, Offset(c.x + s * 0.35f, c.y - s * 0.15f)), glow)
        drawArc(glow, 0f, 180f, true, Offset(c.x - s * 0.5f, c.y + s * 0.0f), Size(s * 1.0f, s * 0.5f))
    }
}

private fun DrawScope.bat(c: Offset, s: Float, flap: Float, color: Color) {
    val wing = s * (0.6f + 0.4f * flap)
    val p = Path().apply {
        moveTo(c.x, c.y)
        quadraticTo(c.x - s * 0.6f, c.y - wing, c.x - s * 1.6f, c.y - wing * 0.4f)
        quadraticTo(c.x - s * 1.2f, c.y + s * 0.05f, c.x - s * 0.9f, c.y + s * 0.15f)
        quadraticTo(c.x - s * 0.6f, c.y, c.x - s * 0.3f, c.y + s * 0.3f)
        lineTo(c.x, c.y + s * 0.15f)
        lineTo(c.x + s * 0.3f, c.y + s * 0.3f)
        quadraticTo(c.x + s * 0.6f, c.y, c.x + s * 0.9f, c.y + s * 0.15f)
        quadraticTo(c.x + s * 1.2f, c.y + s * 0.05f, c.x + s * 1.6f, c.y - wing * 0.4f)
        quadraticTo(c.x + s * 0.6f, c.y - wing, c.x, c.y)
        close()
    }
    drawPath(p, color)
    drawCircle(color, s * 0.28f, Offset(c.x, c.y - s * 0.05f))
}

private fun DrawScope.diya(c: Offset, s: Float, flicker: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x88FFB347), Color.Transparent), Offset(c.x, c.y - s * 0.6f), s * 2.2f), s * 2.2f, Offset(c.x, c.y - s * 0.6f))
    drawArc(Color(0xFFB5501E), 0f, 180f, true, Offset(c.x - s, c.y - s * 0.5f), Size(s * 2f, s * 1.2f))
    val flame = Path().apply {
        moveTo(c.x, c.y - s * (1.0f + 0.25f * flicker))
        quadraticTo(c.x + s * 0.35f, c.y - s * 0.3f, c.x, c.y - s * 0.05f)
        quadraticTo(c.x - s * 0.35f, c.y - s * 0.3f, c.x, c.y - s * (1.0f + 0.25f * flicker))
        close()
    }
    drawPath(flame, Color(0xFFFFC145))
}

// ============================================================================ chat wallpaper

/** The theme's faint pattern behind the conversation. */
fun Modifier.themeWallpaper(dark: Boolean): Modifier {
    val theme = AppThemes.current
    val look = theme.look
    if (look.pattern == Pattern.NONE) return this
    val accent = if (dark) theme.accentDark else theme.accentLight
    val ink = accent.copy(alpha = if (dark) 0.10f else 0.09f)
    val gold = look.ornament.copy(alpha = if (dark) 0.12f else 0.16f)
    return this.drawWithCache {
        val tile = 72.dp.toPx()
        val rnd = Random(look.pattern.ordinal * 31 + 7)
        // per tile: a fixed jitter, so the pattern looks hand-placed but never moves
        val jitter = List(16) { Offset(rnd.nextFloat(), rnd.nextFloat()) }
        onDrawBehind {
            val cols = (size.width / tile).toInt() + 2
            val rows = (size.height / tile).toInt() + 2
            for (r in 0 until rows) for (col in 0 until cols) {
                val j = jitter[(r * 5 + col) % jitter.size]
                val shift = if (r % 2 == 0) 0f else tile / 2
                val c = Offset(col * tile + shift + (j.x - 0.5f) * tile * 0.3f, r * tile + (j.y - 0.5f) * tile * 0.3f)
                val k = (r * 7 + col * 3) % 4
                drawPatternMotif(look.pattern, c, tile, ink, gold, k)
            }
        }
    }
}

private fun DrawScope.drawPatternMotif(p: Pattern, c: Offset, tile: Float, ink: Color, gold: Color, k: Int) {
    val s = tile * 0.14f
    when (p) {
        Pattern.NONE -> Unit
        Pattern.WEBS -> if (k == 0) {
            for (i in 0 until 6) {
                val a = i * PI / 3
                drawLine(ink, c, Offset(c.x + (s * 2.2f * cos(a)).toFloat(), c.y + (s * 2.2f * sin(a)).toFloat()), 1.2f)
            }
            for (ring in 1..3) drawPath(star(6, s * 0.7f * ring, s * 0.62f * ring, c), ink, style = Stroke(1.2f))
        } else if (k == 2) drawCircle(ink, s * 0.35f, c)
        Pattern.STARS8 -> if (k % 2 == 0) drawPath(star(8, s * 1.1f, s * 0.55f, c), gold, style = Stroke(1.6f))
        else if (k == 1) drawPath(crescent(c, s * 0.8f), ink) else drawCircle(gold, s * 0.18f, c)
        Pattern.MANDALA -> if (k % 2 == 0) {
            for (i in 0 until 8) rotate(i * 45f, c) { drawOval(gold, Offset(c.x - s * 0.3f, c.y - s * 1.3f), Size(s * 0.6f, s * 1.0f), style = Stroke(1.4f)) }
            drawCircle(ink, s * 0.35f, c)
        } else drawCircle(gold, s * 0.15f, c)
        Pattern.SNOWFLAKES -> if (k != 3) snowflake(c, s * (if (k == 0) 1.1f else 0.7f), ink, 1.6f) else drawCircle(ink, s * 0.2f, c)
        Pattern.CONFETTI -> rotate(k * 37f + 15f, c) {
            drawRect(if (k % 2 == 0) gold else ink, Offset(c.x - s * 0.5f, c.y - s * 0.18f), Size(s, s * 0.36f))
        }
        Pattern.PETALS -> rotate(k * 50f, c) { drawOval(ink, Offset(c.x - s * 0.45f, c.y - s * 0.8f), Size(s * 0.9f, s * 1.6f)) }
        Pattern.WAVES -> {
            val w = Path().apply {
                moveTo(c.x - tile / 2, c.y)
                var x = c.x - tile / 2
                while (x < c.x + tile / 2) { relativeQuadraticTo(tile / 8, -s * 0.8f, tile / 4, 0f); relativeQuadraticTo(tile / 8, s * 0.8f, tile / 4, 0f); x += tile / 2 }
            }
            drawPath(w, ink, style = Stroke(1.8f, cap = StrokeCap.Round))
        }
        Pattern.RAYS -> if (k == 0) drawCircle(gold, s * 0.9f, c, style = Stroke(1.4f)) else drawLine(ink, Offset(c.x - s, c.y + s), Offset(c.x + s, c.y - s), 1.6f, StrokeCap.Round)
        Pattern.MAPLE -> rotate(k * 40f - 30f, c) { drawPath(maple(c, s * 0.95f), if (k % 2 == 0) ink else gold) }
        Pattern.SPARKLES -> sparkle(c, s * (if (k == 0) 1.0f else 0.55f), if (k % 2 == 0) gold else ink)
        Pattern.CONSTELLATIONS -> {
            drawCircle(gold, s * 0.16f, c)
            if (k < 2) {
                val e = Offset(c.x + tile * 0.42f, c.y + tile * (if (k == 0) 0.2f else -0.25f))
                drawLine(ink, c, e, 1f)
                drawCircle(gold, s * 0.12f, e)
            }
        }
        Pattern.HEARTS -> drawPath(heart(c, s * (if (k == 0) 0.9f else 0.55f)), if (k % 2 == 0) ink else gold)
        Pattern.GRID -> {
            drawLine(ink, Offset(c.x - tile / 2, c.y), Offset(c.x + tile / 2, c.y), 1f)
            drawLine(ink, Offset(c.x, c.y - tile / 2), Offset(c.x, c.y + tile / 2), 1f)
        }
    }
}

// ============================================================================ sky decorations

/** Drawn over the sky at the top of the home and chat screens. [t] runs 0..1 every minute. */
internal fun DrawScope.drawThemeSky(night: Boolean, t: Float) {
    val look = AppThemes.current.look
    if (look.skyTint.alpha > 0f) drawRect(look.skyTint)
    val w = size.width; val h = size.height
    val s = 10.dp.toPx()
    when (look.garland) {
        Garland.NONE -> Unit
        Garland.LIGHTS -> {
            // a drooping wire of coloured bulbs that twinkle
            val colors = listOf(Color(0xFFE53935), Color(0xFFFFC145), Color(0xFF43A047), Color(0xFF4FC3F7))
            val sag = h * 0.12f
            val wire = Path().apply { moveTo(0f, h * 0.05f); quadraticTo(w * 0.25f, h * 0.05f + sag * 2, w * 0.5f, h * 0.05f); quadraticTo(w * 0.75f, h * 0.05f + sag * 2, w, h * 0.05f) }
            drawPath(wire, Color(0xFF1E3B2A), style = Stroke(2.dp.toPx()))
            val n = 14
            for (i in 0..n) {
                val x = w * i / n
                val u = (x % (w / 2)) / (w / 2)
                val y = h * 0.05f + sag * 2 * 2 * u * (1 - u) + s * 0.5f
                val on = 0.55f + 0.45f * sin(t * 2 * PI.toFloat() * 20 + i * 1.7f)
                val col = colors[i % colors.size]
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f * on), Color.Transparent), Offset(x, y), s * 1.6f), s * 1.6f, Offset(x, y))
                drawOval(col.copy(alpha = 0.6f + 0.4f * on), Offset(x - s * 0.32f, y - s * 0.45f), Size(s * 0.64f, s * 0.9f))
            }
        }
        Garland.LANTERNS -> {
            drawPath(crescent(Offset(w * 0.16f, h * 0.24f), s * 1.6f), Color(0xFFFFE8A3))
            listOf(0.42f to 0.22f, 0.6f to 0.36f, 0.78f to 0.18f, 0.92f to 0.3f).forEachIndexed { i, (fx, fy) ->
                val sway = sin(t * 2 * PI.toFloat() * 6 + i) * s * 0.3f
                val c = Offset(w * fx + sway, h * fy)
                drawLine(Color(0x99D4AF37), Offset(w * fx, 0f), Offset(c.x, c.y - s * 1.2f), 1.5f)
                lantern(c, s * (if (i % 2 == 0) 1.1f else 0.85f), Color(0xFFB8860B), Color(0xFFFFD27A))
            }
            for (i in 0 until 9) {
                val tw = 0.4f + 0.6f * abs(sin(t * 2 * PI.toFloat() * 10 + i * 2.1f))
                drawPath(star(8, s * 0.35f, s * 0.16f, Offset(w * (0.05f + 0.11f * i), h * (0.08f + 0.06f * (i % 3)))), Color(0xFFFFE8A3).copy(alpha = tw))
            }
        }
        Garland.MARIGOLD -> {
            // a toran: strings of marigolds with mango leaves
            for (strand in 0 until 2) {
                val sag = h * (0.1f + 0.06f * strand)
                val n = 22
                for (i in 0..n) {
                    val x = w * i / n
                    val u = i.toFloat() / n
                    val y = s * 0.6f + sag * 4 * u * (1 - u) * (if (strand == 0) 1f else 0.7f)
                    drawCircle(if ((i + strand) % 2 == 0) Color(0xFFFF9800) else Color(0xFFFFC107), s * 0.6f, Offset(x, y))
                    drawCircle(Color(0x55B5501E), s * 0.25f, Offset(x, y))
                }
            }
            for (i in 0 until 7) {
                val x = w * (0.07f + 0.143f * i)
                drawPath(leafPath(Offset(x, s * 1.9f), s * 0.9f), Color(0xFF2E7D32))
            }
        }
        Garland.PUMPKINS -> {
            // a cobweb in the corner, a moon-lit pair of pumpkins on the ground
            val corner = Offset(0f, 0f)
            for (i in 0..5) { val a = i * PI / 10; drawLine(Color(0x88FFFFFF), corner, Offset((s * 6 * cos(a)).toFloat(), (s * 6 * sin(a)).toFloat()), 1.2f) }
            for (ring in 1..4) drawArc(Color(0x66FFFFFF), 0f, 90f, false, Offset(-s * 1.4f * ring, -s * 1.4f * ring), Size(s * 2.8f * ring, s * 2.8f * ring), style = Stroke(1.2f))
            pumpkin(Offset(w * 0.12f, h * 0.84f), s * 1.3f, face = night)
            pumpkin(Offset(w * 0.26f, h * 0.88f), s * 0.9f, face = night)
        }
        Garland.STREAMERS -> {
            val colors = listOf(Color(0xFFE2B007), Color(0xFFC792EA), Color(0xFF4FC3F7), Color(0xFFFF7AA2))
            for (i in 0 until 6) {
                val x0 = w * (0.08f + 0.17f * i)
                val p = Path().apply {
                    moveTo(x0, 0f)
                    var y = 0f
                    var d = 1
                    while (y < h * 0.4f) { relativeQuadraticTo(s * d, s * 0.8f, 0f, s * 1.6f); y += s * 1.6f; d = -d }
                }
                drawPath(p, colors[i % colors.size].copy(alpha = 0.85f), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
            for (i in 0 until 4) {
                val c = Offset(w * (0.16f + 0.22f * i), h * (0.42f + 0.06f * (i % 2)))
                drawLine(Color(0x88FFFFFF), Offset(c.x, 0f), c, 1f)
                drawPath(star(5, s * 0.8f, s * 0.35f, c), Color(0xFFE2B007))
            }
        }
        Garland.BLOSSOM -> {
            // a cherry branch reaching in from the top right
            val branch = Path().apply { moveTo(w, h * 0.05f); quadraticTo(w * 0.75f, h * 0.02f, w * 0.52f, h * 0.2f); moveTo(w * 0.75f, h * 0.06f); quadraticTo(w * 0.7f, h * 0.2f, w * 0.62f, h * 0.32f) }
            drawPath(branch, Color(0xFF5D3A2E), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            listOf(0.55f to 0.2f, 0.62f to 0.14f, 0.7f to 0.07f, 0.8f to 0.05f, 0.9f to 0.08f, 0.64f to 0.3f, 0.7f to 0.22f, 0.97f to 0.03f).forEachIndexed { i, (fx, fy) ->
                val c = Offset(w * fx, h * fy)
                for (k in 0 until 5) rotate(k * 72f + i * 11f, c) { drawOval(Color(0xFFFFB7D0), Offset(c.x - s * 0.28f, c.y - s * 0.75f), Size(s * 0.56f, s * 0.7f)) }
                drawCircle(Color(0xFFD6468A), s * 0.18f, c)
            }
        }
        Garland.GULLS, Garland.BIRDS -> {
            val col = if (look.garland == Garland.GULLS) Color(0xCCFFFFFF) else Color(0xAA3A1A14)
            for (i in 0 until 4) {
                val x = ((t * (0.6f + 0.15f * i) + i * 0.27f) % 1f) * (w + s * 8) - s * 4
                val y = h * (0.18f + 0.08f * i)
                val flap = sin(t * 2 * PI.toFloat() * 30 + i) * s * 0.25f
                val b = Path().apply { moveTo(x - s, y - flap); quadraticTo(x - s * 0.4f, y - s * 0.5f, x, y); quadraticTo(x + s * 0.4f, y - s * 0.5f, x + s, y - flap) }
                drawPath(b, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Garland.LEAVES -> {
            val branch = Path().apply { moveTo(0f, h * 0.04f); quadraticTo(w * 0.25f, h * 0.02f, w * 0.45f, h * 0.16f) }
            drawPath(branch, Color(0xFF5D3A1E), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            listOf(0.08f to 0.08f, 0.16f to 0.12f, 0.24f to 0.06f, 0.32f to 0.15f, 0.4f to 0.1f, 0.44f to 0.22f).forEachIndexed { i, (fx, fy) ->
                val c = Offset(w * fx, h * fy)
                rotate(i * 35f - 20f, c) { drawPath(maple(c, s * 0.9f), listOf(Color(0xFFD9822B), Color(0xFFC0392B), Color(0xFFE2B007))[i % 3]) }
            }
        }
        Garland.HEARTS -> {
            for (i in 0 until 6) {
                val x = w * (0.1f + 0.16f * i)
                val len = h * (0.14f + 0.1f * ((i * 3) % 4) / 3f)
                drawLine(Color(0x88FFFFFF), Offset(x, 0f), Offset(x, len), 1f)
                val sw = sin(t * 2 * PI.toFloat() * 5 + i) * 6f
                rotate(sw, Offset(x, 0f)) { drawPath(heart(Offset(x, len + s * 0.6f), s * 0.7f), if (i % 2 == 0) Color(0xFFFF88A6) else Color(0xFFE8B4A0)) }
            }
        }
    }
}

// ============================================================================ what drifts over the app

private class Mote(val x: Float, val y: Float, val size: Float, val speed: Float, val phase: Float)

/**
 * The theme's gentle motion over the whole app: snow, petals, bubbles, lanterns… Few, slow and
 * faint, never in the way of a touch. Off in Efficiency mode, with lite animations, or when the
 * user turns theme effects off.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ThemeAmbience(modifier: Modifier = Modifier) {
    val theme = AppThemes.current
    val kind = theme.look.ambience
    if (kind == Ambience.NONE || LocalEfficiency.current || !AppThemes.effects) return
    // while typing, the drifting decoration rests: every keyboard (Gboard, Ridmik, SwiftKey,
    // Samsung…) gets the whole frame time for its own work, also on slower phones
    if (WindowInsets.isImeVisible) return
    val dark = LocalDark.current
    val motes = remember(kind) {
        val r = Random(kind.ordinal + 11)
        val n = when (kind) { Ambience.SNOW -> 34; Ambience.FIREWORKS -> 5; Ambience.BATS -> 4; Ambience.LANTERNS -> 7; Ambience.GLOW -> 6; else -> 16 }
        List(n) { Mote(r.nextFloat(), r.nextFloat(), 0.5f + r.nextFloat(), 0.6f + r.nextFloat() * 0.8f, r.nextFloat()) }
    }
    val time by rememberInfiniteTransition(label = "ambience").animateFloat(
        0f, 1f, infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Restart), label = "ambienceTime",
    )
    val accent = if (dark) theme.accentDark else theme.accentLight
    val ornament = theme.look.ornament
    // its own layer: each animation frame redraws only the motes, never the screen below them
    Canvas(modifier.graphicsLayer()) {
        val w = size.width; val h = size.height
        val u = 1.dp.toPx()
        val tau = 2 * PI.toFloat()
        motes.forEachIndexed { i, m ->
            // each mote loops over the screen on its own clock
            val loop = (time * m.speed * 6f + m.phase) % 1f
            when (kind) {
                Ambience.SNOW -> {
                    val x = m.x * w + sin(loop * tau * 2 + m.phase * 6) * 18 * u
                    val y = loop * (h + 20 * u) - 10 * u
                    val col = if (dark) Color.White.copy(alpha = 0.55f) else Color(0xFF9DB8CF).copy(alpha = 0.7f)
                    drawCircle(col, (1.6f + 2.2f * m.size) * u, Offset(x, y))
                }
                Ambience.PETALS, Ambience.LEAVES -> {
                    val x = m.x * w + sin(loop * tau * 1.5f + m.phase * 6) * 30 * u
                    val y = loop * (h + 30 * u) - 15 * u
                    val c = Offset(x, y)
                    rotate(loop * 360f * 2 + m.phase * 180, c) {
                        if (kind == Ambience.PETALS) drawOval(Color(0xFFFFB7D0).copy(alpha = if (dark) 0.5f else 0.75f), Offset(c.x - 4 * u * m.size, c.y - 6 * u * m.size), Size(8 * u * m.size, 12 * u * m.size))
                        else drawPath(maple(c, 7 * u * m.size), listOf(Color(0xFFD9822B), Color(0xFFC0392B), Color(0xFFE2B007))[i % 3].copy(alpha = 0.55f))
                    }
                }
                Ambience.BUBBLES -> {
                    val x = m.x * w + sin(loop * tau * 3 + m.phase * 6) * 8 * u
                    val y = h + 10 * u - loop * (h + 20 * u)
                    val r = (3f + 5f * m.size) * u
                    val col = if (dark) Color(0xFF7FE3F0) else accent
                    drawCircle(col.copy(alpha = 0.35f), r, Offset(x, y), style = Stroke(1.2f * u))
                    drawCircle(Color.White.copy(alpha = 0.5f), r * 0.25f, Offset(x - r * 0.35f, y - r * 0.35f))
                }
                Ambience.LANTERNS -> {
                    val x = m.x * w + sin(loop * tau + m.phase * 6) * 12 * u
                    val y = h + 30 * u - loop * (h + 60 * u)
                    lantern(Offset(x, y), 7 * u * m.size, Color(0xFFB8860B).copy(alpha = 0.55f), Color(0xFFFFD27A).copy(alpha = 0.45f))
                }
                Ambience.EMBERS -> {
                    val x = m.x * w + sin(loop * tau * 2 + m.phase * 6) * 10 * u
                    val y = h - loop * h * 0.9f
                    val fade = (1 - loop)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB347).copy(alpha = 0.5f * fade), Color.Transparent), Offset(x, y), 6 * u), 6 * u, Offset(x, y))
                    drawCircle(Color(0xFFFFD27A).copy(alpha = 0.8f * fade), 1.4f * u * m.size + u, Offset(x, y))
                    if (i < 3) diya(Offset(w * (0.2f + 0.3f * i), h - 14 * u), 7 * u, sin(time * tau * 300 + i).coerceIn(-1f, 1f))
                }
                Ambience.BATS -> {
                    val x = loop * (w + 80 * u) - 40 * u
                    val y = h * (0.12f + 0.5f * m.y) + sin(loop * tau * 3) * 20 * u
                    bat(Offset(x, y), 9 * u * m.size, (sin(time * tau * 600 + i) + 1) / 2, (if (dark) Color(0xFF8E44AD) else Color(0xFF3B2A3F)).copy(alpha = 0.55f))
                }
                Ambience.FIREWORKS -> {
                    // each burst: rises, opens, fades
                    val c = Offset(w * (0.15f + 0.7f * m.x), h * (0.1f + 0.35f * m.y))
                    if (loop > 0.25f) {
                        val k = (loop - 0.25f) / 0.75f
                        val col = listOf(Color(0xFFE2B007), Color(0xFFC792EA), Color(0xFF4FC3F7), Color(0xFFFF7AA2), accent)[i % 5]
                        for (j in 0 until 14) {
                            val a = j * tau / 14
                            val r = 46 * u * m.size * k
                            drawCircle(col.copy(alpha = 0.6f * (1 - k)), 2 * u, Offset(c.x + cos(a) * r, c.y + sin(a) * r + k * k * 20 * u))
                        }
                    } else {
                        val y = h - (h - c.y) * (loop / 0.25f)
                        drawCircle(Color(0xAAFFE08A), 1.8f * u, Offset(c.x, y))
                    }
                }
                Ambience.GLOW -> {
                    val x = m.x * w + sin(loop * tau + m.phase * 6) * 40 * u
                    val y = m.y * h + cos(loop * tau + m.phase * 6) * 30 * u
                    val r = 60 * u * m.size
                    drawCircle(Brush.radialGradient(listOf(ornament.copy(alpha = 0.14f), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
                }
                Ambience.SPARKLES, Ambience.STARS -> {
                    val tw = sin(loop * tau).coerceAtLeast(0f)
                    val c = Offset(m.x * w, m.y * h)
                    if (kind == Ambience.SPARKLES) sparkle(c, (3 + 4 * m.size) * u * tw, ornament.copy(alpha = 0.6f * tw))
                    else {
                        drawCircle((if (dark) Color.White else accent).copy(alpha = 0.5f * tw), (1 + m.size) * u, c)
                        if (i == 0 && loop < 0.08f) {
                            // a shooting star now and then
                            val k = loop / 0.08f
                            val s0 = Offset(w * 0.9f - k * w * 0.6f, h * 0.08f + k * h * 0.15f)
                            drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.7f)), Offset(s0.x + 40 * u, s0.y - 10 * u), s0), Offset(s0.x + 40 * u, s0.y - 10 * u), s0, 2 * u)
                        }
                    }
                }
                Ambience.HEARTS -> {
                    val x = m.x * w + sin(loop * tau * 2 + m.phase * 6) * 14 * u
                    val y = h + 10 * u - loop * (h + 20 * u)
                    drawPath(heart(Offset(x, y), (4 + 4 * m.size) * u), Color(0xFFFF88A6).copy(alpha = 0.4f * (1 - loop * 0.5f)))
                }
                Ambience.NONE -> Unit
            }
        }
    }
}

/** A small preview of a theme for the picker: its background, sky, two bubbles. */
@Composable
fun ThemePreview(theme: app.amend.messenger.ui.theme.AppTheme, dark: Boolean, modifier: Modifier = Modifier) {
    val look = theme.look
    val accent = if (dark) theme.accentDark else theme.accentLight
    val bg = if (dark) look.darkBg else look.lightBg
    val surface = if (dark) look.darkSurface else look.lightSurface
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(bg)
        val sky = if (look.alwaysNight || dark) listOf(Color(0xFF0B1A3A), Color(0xFF1C2F5A)) else listOf(Color(0xFF7EC8F2), Color(0xFFCDEBFA))
        drawRect(Brush.verticalGradient(sky), size = Size(w, h * 0.38f))
        if (look.skyTint.alpha > 0f) drawRect(look.skyTint, size = Size(w, h * 0.38f))
        drawOval(if (dark || look.alwaysNight) look.hillNight else look.hillDay, Offset(-w * 0.2f, h * 0.3f), Size(w * 1.4f, h * 0.2f))
        val u = w / 60f
        // a received bubble and a sent one, in the theme's own shape
        val r = when (look.bubble) { BubbleStyle.SHARP -> 1f; BubbleStyle.TAG -> 2f; BubbleStyle.PILL, BubbleStyle.PETAL -> 6f; else -> 4f } * u
        drawRoundRect(lerp(surface, accent, 0.12f), Offset(5 * u, h * 0.5f), Size(w * 0.55f, h * 0.14f), androidx.compose.ui.geometry.CornerRadius(r))
        drawRoundRect(accent, Offset(w * 0.38f, h * 0.7f), Size(w * 0.55f, h * 0.14f), androidx.compose.ui.geometry.CornerRadius(r))
        when (look.ambience) {
            Ambience.SNOW -> for (i in 0 until 8) drawCircle(Color.White.copy(alpha = 0.8f), u * 0.9f, Offset(w * ((i * 37) % 100) / 100f, h * ((i * 53) % 90) / 100f))
            Ambience.PETALS -> for (i in 0 until 5) drawOval(Color(0xFFFFB7D0), Offset(w * ((i * 41) % 100) / 100f, h * ((i * 29) % 80) / 100f), Size(2 * u, 3 * u))
            Ambience.BUBBLES -> for (i in 0 until 5) drawCircle(Color(0xFF7FE3F0), 2 * u, Offset(w * ((i * 43) % 100) / 100f, h * (0.4f + ((i * 17) % 50) / 100f)), style = Stroke(u * 0.5f))
            else -> Unit
        }
    }
}
