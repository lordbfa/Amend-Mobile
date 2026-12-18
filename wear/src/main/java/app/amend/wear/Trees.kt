package app.amend.wear

// The phone's trees, drawn the same way on the watch: same species, same seeds, same shapes.
// Copied from the phone app (eco/Forest.kt and ui/components/ProceduralTree.kt); keep them in step.

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Visual "DNA" of a procedurally drawn tree. All values are normalised 0..1 unless noted. */
data class TreeSpecies(
    val name: String,
    val emoji: String,
    val trunkHue: Float,      // degrees
    val leafHue: Float,       // degrees
    val leafSat: Float,
    val bloomHue: Float?,     // flowers/blossom colour, null = none
    val branchAngle: Float,   // degrees between child branches
    val depth: Int,           // recursion depth at full growth
    val shrink: Float,        // child branch length ratio
    val crown: Float,         // leaf cluster size
    val conifer: Boolean,
    /** Share of branch tips that carry flowers (0 = none, 1 = covered). */
    val bloomDensity: Float = 0.6f,
    /** Flower colour saturation / lightness (white blossom = low sat, high light). */
    val bloomSat: Float = 0.75f,
    val bloomLight: Float = 0.78f,
    /** Flowers' centre colour hue (e.g. yellow eye of frangipani), null = same as petals. */
    val bloomEyeHue: Float? = null,
    /** How full the leaf canopy is (bare-branched bloomers like silk cotton use less). */
    val foliage: Float = 1f,
    /** Branches droop (willow, wisteria). */
    val weeping: Boolean = false,
    /** Ball-shaped blooms (kadam) instead of five-petal flowers. */
    val ballBlooms: Boolean = false,
) {
    val flowering: Boolean get() = bloomHue != null
}

object Species {
    /** The original eight. Trees grown before amend 4.2 keep their species through these. */
    val classic = listOf(
        TreeSpecies("Oak", "🌳", 28f, 112f, 0.55f, null, 26f, 8, 0.74f, 1.0f, false),
        TreeSpecies("Birch", "🌿", 40f, 88f, 0.62f, null, 18f, 8, 0.78f, 0.75f, false),
        TreeSpecies("Pine", "🌲", 22f, 150f, 0.45f, null, 0f, 7, 0.80f, 0.9f, true),
        TreeSpecies("Cherry", "🌸", 15f, 105f, 0.50f, 335f, 30f, 7, 0.72f, 1.1f, false),
        TreeSpecies("Baobab", "🌴", 30f, 95f, 0.50f, null, 40f, 6, 0.62f, 1.2f, false),
        TreeSpecies("Maple", "🍁", 20f, 20f, 0.80f, null, 28f, 8, 0.73f, 1.05f, false),
        TreeSpecies("Jacaranda", "💜", 25f, 120f, 0.40f, 270f, 32f, 7, 0.72f, 1.15f, false),
        TreeSpecies("Willow", "🌾", 35f, 80f, 0.50f, null, 14f, 8, 0.80f, 0.85f, false, weeping = true),
    )

    /** Flowering trees (amend 4.2), many from Bangladesh and South Asia. */
    val flowering = listOf(
        TreeSpecies("Sakura", "🌸", 12f, 110f, 0.35f, 338f, 30f, 7, 0.72f, 1.05f, false, bloomDensity = 0.95f, bloomSat = 0.7f, bloomLight = 0.84f, foliage = 0.45f),
        TreeSpecies("Krishnachura", "🔥", 22f, 115f, 0.55f, 8f, 40f, 7, 0.70f, 1.25f, false, bloomDensity = 0.9f, bloomSat = 0.9f, bloomLight = 0.52f, foliage = 0.8f),
        TreeSpecies("Radhachura", "💛", 24f, 105f, 0.55f, 48f, 34f, 7, 0.72f, 1.05f, false, bloomDensity = 0.75f, bloomSat = 0.95f, bloomLight = 0.58f),
        TreeSpecies("Sonalu", "🌼", 26f, 100f, 0.50f, 52f, 26f, 8, 0.74f, 1.0f, false, bloomDensity = 0.85f, bloomSat = 0.95f, bloomLight = 0.6f, weeping = true),
        TreeSpecies("Jarul", "💐", 20f, 118f, 0.45f, 292f, 28f, 7, 0.73f, 1.05f, false, bloomDensity = 0.8f, bloomSat = 0.55f, bloomLight = 0.7f),
        TreeSpecies("Shimul", "🌺", 30f, 110f, 0.45f, 2f, 44f, 6, 0.70f, 0.9f, false, bloomDensity = 0.9f, bloomSat = 0.85f, bloomLight = 0.5f, foliage = 0.2f),
        TreeSpecies("Kadam", "🟠", 28f, 120f, 0.55f, 38f, 30f, 7, 0.73f, 1.15f, false, bloomDensity = 0.5f, bloomSat = 0.95f, bloomLight = 0.6f, ballBlooms = true),
        TreeSpecies("Magnolia", "🤍", 18f, 120f, 0.40f, 330f, 32f, 6, 0.72f, 1.1f, false, bloomDensity = 0.8f, bloomSat = 0.45f, bloomLight = 0.9f, foliage = 0.5f),
        TreeSpecies("Champa", "🏵️", 30f, 125f, 0.45f, 48f, 36f, 6, 0.68f, 1.0f, false, bloomDensity = 0.7f, bloomSat = 0.25f, bloomLight = 0.95f, bloomEyeHue = 50f),
        TreeSpecies("Bougainvillea", "🌷", 22f, 115f, 0.50f, 318f, 38f, 6, 0.70f, 0.95f, false, bloomDensity = 0.95f, bloomSat = 0.85f, bloomLight = 0.6f),
        TreeSpecies("Wisteria", "🪻", 26f, 100f, 0.40f, 268f, 22f, 7, 0.76f, 0.95f, false, bloomDensity = 0.9f, bloomSat = 0.55f, bloomLight = 0.72f, weeping = true),
        TreeSpecies("Dogwood", "🌼", 20f, 112f, 0.45f, 0f, 30f, 7, 0.72f, 1.0f, false, bloomDensity = 0.8f, bloomSat = 0.05f, bloomLight = 0.96f, bloomEyeHue = 70f),
        TreeSpecies("Apple blossom", "🍎", 18f, 108f, 0.50f, 350f, 30f, 7, 0.72f, 1.05f, false, bloomDensity = 0.8f, bloomSat = 0.45f, bloomLight = 0.9f),
        TreeSpecies("Rhododendron", "🌺", 24f, 130f, 0.45f, 328f, 40f, 5, 0.66f, 1.2f, false, bloomDensity = 0.85f, bloomSat = 0.7f, bloomLight = 0.68f),
    )

    /** Every species there is. */
    val all = classic + flowering

    /** Seeds made from amend 4.2 on carry this marker in bytes 1–2 and pick from [all]. */
    private const val MARK_1 = 0xA7
    private const val MARK_2 = 0x3E

    fun fromSeed(seed: ByteArray): TreeSpecies {
        val b0 = seed[0].toInt() and 0xff
        val marked = seed.size >= 3 && (seed[1].toInt() and 0xff) == MARK_1 && (seed[2].toInt() and 0xff) == MARK_2
        return if (marked) all[b0 % all.size] else classic[b0 % classic.size]
    }

}

/**
 * Draws a procedurally grown tree. Every tree is unique ([seed]) but repeatable,
 * grows smoothly with [progress] (0 = seed, 1 = mature) and sways with [sway]
 * (radians, typically a small oscillating value). [shake] adds a stronger
 * wobble when the user taps the tree.
 */
internal fun DrawScope.drawTree(
    species: TreeSpecies,
    progress: Float,
    seed: Int,
    base: Offset,
    height: Float,
    sway: Float,
    shake: Float = 0f,
    night: Boolean = false,
    autumn: Float = 0f,
    snow: Float = 0f,
) {
    val p = progress.coerceIn(0f, 1f)
    if (p < 0.1f) {
        drawSeedling(base, height, p / 0.1f, sway)
        return
    }
    val g = (p - 0.1f) / 0.9f // 0..1 growth after sprouting
    if (species.conifer) {
        drawConifer(species, g, base, height, sway + shake, night, snow)
        return
    }
    val model = TreeModels.get(species, seed, g)
    val trunk = if (night) model.trunkNight else model.trunkDay
    val bark = if (night) model.barkNight else model.barkDay
    val barkLight = if (night) model.barkLightNight else model.barkLightDay
    val detailed = height > 140f
    // soft shadow on the ground
    if (detailed) {
        val w = height * (0.18f + 0.32f * g) * species.crown
        drawOval(Color.Black.copy(alpha = if (night) 0.22f else 0.14f), Offset(base.x - w / 2, base.y - height * 0.012f), Size(w, height * 0.035f))
    }
    // Positions are recomputed each frame (cheap trig); the shape itself is cached.
    val n = model.count
    val ex = model.scratchX
    val ey = model.scratchY
    val ang = model.scratchA
    val swayAll = sway + shake
    for (i in 0 until n) {
        val parent = model.parent[i]
        val sx = if (parent < 0) base.x else ex[parent]
        val sy = if (parent < 0) base.y else ey[parent]
        val pa = if (parent < 0) 0f else ang[parent]
        val level = model.level[i]
        val a = pa + model.relAngle[i] + swayAll * (0.15f + level * 0.12f)
        val len = model.len[i] * height
        ang[i] = a
        ex[i] = sx + cos(a) * len
        ey[i] = sy + sin(a) * len
        val w = model.width[i] * height
        if (detailed && level <= 3) {
            // bark: darker edge, the wood, and light catching the left side
            drawLine(bark, Offset(sx, sy), Offset(ex[i], ey[i]), strokeWidth = w * 1.18f, cap = StrokeCap.Round)
            drawLine(trunk, Offset(sx, sy), Offset(ex[i], ey[i]), strokeWidth = w, cap = StrokeCap.Round)
            val nx = -sin(a) * w * 0.22f
            val ny = cos(a) * w * 0.22f
            drawLine(barkLight, Offset(sx + nx, sy + ny), Offset(ex[i] + nx, ey[i] + ny), strokeWidth = w * 0.22f, cap = StrokeCap.Round)
        } else {
            drawLine(trunk, Offset(sx, sy), Offset(ex[i], ey[i]), strokeWidth = w, cap = StrokeCap.Round)
        }
        if (parent < 0 && detailed) {
            // root flare where the trunk meets the ground
            val flare = Path().apply {
                moveTo(sx - w * 1.1f, sy + w * 0.15f)
                quadraticTo(sx - w * 0.4f, sy - w * 0.2f, sx - w * 0.35f, sy - w * 1.2f)
                lineTo(sx + w * 0.35f, sy - w * 1.2f)
                quadraticTo(sx + w * 0.4f, sy - w * 0.2f, sx + w * 1.1f, sy + w * 0.15f)
                close()
            }
            drawPath(flare, trunk)
        }
    }
    val leafR = height * 0.045f * species.crown * (0.5f + 0.5f * g)
    val colors = if (night) model.leafNight else model.leafDay
    val a = autumn.coerceIn(0f, 1f)
    // weeping trees: hanging strands under every tip
    if (species.weeping && g > 0.3f) {
        val strand = colors[0].copy(alpha = 0.75f)
        for (k in 0 until model.leafCount step 3) {
            val node = model.leafNode[k]
            val x = ex[node] + model.leafDx[k] * leafR * 0.5f
            val y = ey[node]
            val drop = leafR * (2.2f + model.leafScale[k] * 1.6f) * g
            val drift = swayAll * drop * 0.6f
            drawLine(strand, Offset(x, y), Offset(x + drift, y + drop), strokeWidth = leafR * 0.28f, cap = StrokeCap.Round)
        }
    }
    // canopy, back to front: a shaded underside, the leaves, and sunlit tops
    for (o in 0 until model.leafCount) {
        val k = model.leafOrder[o]
        val node = model.leafNode[k]
        val base0 = colors[k]
        val col = if (a > 0f) lerp(base0, AUTUMN_LEAF[k % AUTUMN_LEAF.size], a * 0.8f) else base0
        val r = leafR * model.leafScale[k]
        val cx = ex[node] + model.leafDx[k] * leafR
        val cy = ey[node] + model.leafDy[k] * leafR
        if (detailed && k % 2 == 0) drawCircle(lerp(col, Color.Black, 0.28f), r * 1.04f, Offset(cx + r * 0.22f, cy + r * 0.28f))
        drawCircle(col, r, Offset(cx, cy))
        if (detailed && k % 3 == 0) drawCircle(lerp(col, Color(0xFFFFF6C8), if (night) 0.12f else 0.32f), r * 0.52f, Offset(cx - r * 0.28f, cy - r * 0.32f))
    }
    // snow settling on the crown
    if (snow > 0.02f) {
        val s = snow.coerceIn(0f, 1f)
        val cap = Color.White.copy(alpha = 0.85f * s)
        for (k in 0 until model.leafCount step 2) {
            val node = model.leafNode[k]
            drawCircle(
                cap,
                leafR * model.leafScale[k] * 0.72f,
                Offset(ex[node] + model.leafDx[k] * leafR, ey[node] + model.leafDy[k] * leafR - leafR * 0.4f * s),
            )
        }
    }
    if (model.bloomCount > 0 && g > 0.45f && a < 0.4f && snow < 0.3f) {
        val petal = if (night) model.bloomNight else model.bloomDay
        val eye = if (night) model.eyeNight else model.eyeDay
        val open = ((g - 0.45f) / 0.35f).coerceIn(0.3f, 1f)
        val br = leafR * 0.42f * open
        for (k in 0 until model.bloomCount) {
            val node = model.bloomNode[k]
            val cx = ex[node] + model.bloomDx[k] * leafR
            val cy = ey[node] + model.bloomDy[k] * leafR
            if (!detailed || br < 3f) {
                drawCircle(petal, br, Offset(cx, cy))
            } else if (species.ballBlooms) {
                drawCircle(petal, br * 1.1f, Offset(cx, cy))
                drawCircle(lerp(petal, Color.White, 0.45f), br * 0.45f, Offset(cx - br * 0.3f, cy - br * 0.3f))
            } else {
                // five petals around a small eye, each flower turned a little differently
                val turn = k * 0.7f
                for (pi in 0 until 5) {
                    val pa = turn + pi * (2f * PI.toFloat() / 5f)
                    drawCircle(petal, br * 0.55f, Offset(cx + cos(pa) * br * 0.55f, cy + sin(pa) * br * 0.55f))
                }
                drawCircle(eye, br * 0.32f, Offset(cx, cy))
            }
        }
    }
}

/**
 * The branching shape of one tree at one growth step, built once and reused
 * every frame. Growth is bucketed to 1 % steps so a growing tree rebuilds only
 * when it visibly changes.
 */
internal class TreeModel(
    val depth: Int,
    val count: Int,
    val parent: IntArray,
    val level: IntArray,
    val relAngle: FloatArray,
    val len: FloatArray,      // fraction of the tree height
    val width: FloatArray,    // fraction of the tree height
    val leafCount: Int,
    val leafNode: IntArray,
    val leafDx: FloatArray,
    val leafDy: FloatArray,
    val leafScale: FloatArray,
    /** Leaf indices back to front (higher on the tree first), for depth. */
    val leafOrder: IntArray,
    val leafDay: Array<Color>,
    val leafNight: Array<Color>,
    val bloomCount: Int,
    val bloomNode: IntArray,
    val bloomDx: FloatArray,
    val bloomDy: FloatArray,
    val bloomDay: Color,
    val bloomNight: Color,
    val trunkDay: Color,
    val trunkNight: Color,
    val barkDay: Color,
    val barkNight: Color,
    val barkLightDay: Color,
    val barkLightNight: Color,
    val eyeDay: Color,
    val eyeNight: Color,
) {
    val scratchX = FloatArray(count)
    val scratchY = FloatArray(count)
    val scratchA = FloatArray(count)
}

/** Sort key for leaf depth: leaves drawn top/back first. */
private fun ey0(i: Int, dy: FloatArray): Float = -dy[i]

internal object TreeModels {
    private val cache = object : LinkedHashMap<String, TreeModel>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TreeModel>?) = size > 96
    }

    fun get(species: TreeSpecies, seed: Int, g: Float): TreeModel {
        val step = (g * 100).toInt().coerceIn(0, 100)
        val key = "${species.name}:$seed:$step"
        synchronized(cache) { cache[key]?.let { return it } }
        val m = build(species, seed, step / 100f)
        synchronized(cache) { cache[key] = m }
        return m
    }

    private fun build(species: TreeSpecies, seed: Int, g: Float): TreeModel {
        val rnd = Random(seed)
        val depth = max(2, (2 + (species.depth - 2) * g).toInt())
        val parents = ArrayList<Int>(); val levels = ArrayList<Int>()
        val rel = ArrayList<Float>(); val lens = ArrayList<Float>(); val widths = ArrayList<Float>()
        val tips = ArrayList<Int>()
        fun branch(parent: Int, relAngle: Float, len: Float, width: Float, level: Int) {
            val idx = parents.size
            parents.add(parent); levels.add(level); rel.add(relAngle); lens.add(len); widths.add(width)
            if (level >= depth) { tips.add(idx); return }
            if (level >= depth - 2) tips.add(idx)
            val spread = species.branchAngle * (PI.toFloat() / 180f)
            val children = if (rnd.nextFloat() < 0.3f && level > 1) 3 else 2
            for (i in 0 until children) {
                val offset = when (children) {
                    2 -> if (i == 0) -spread else spread
                    else -> (i - 1) * spread
                }
                val jitter = (rnd.nextFloat() - 0.5f) * spread * 0.5f
                val shrink = species.shrink * (0.88f + rnd.nextFloat() * 0.2f)
                branch(idx, offset + jitter, len * shrink, width * 0.68f, level + 1)
            }
        }
        branch(-1, -PI.toFloat() / 2, 0.2f + 0.14f * g, 0.018f + 0.03f * g, 1)

        val leafRnd = Random(seed * 31 + 7)
        val perTip = if (species.foliage >= 0.99f) 3 else if (species.foliage >= 0.5f) 2 else 1
        val nLeaves = (tips.size * perTip).coerceAtLeast(1)
        val leafNode = IntArray(nLeaves); val dx = FloatArray(nLeaves); val dy = FloatArray(nLeaves); val sc = FloatArray(nLeaves)
        val day = arrayOfNulls<Color>(nLeaves); val night = arrayOfNulls<Color>(nLeaves)
        var k = 0
        tips.forEach { t ->
            repeat(perTip) {
                if (k >= nLeaves) return@repeat
                leafNode[k] = t
                dx[k] = (leafRnd.nextFloat() - 0.5f) * 1.6f
                dy[k] = (leafRnd.nextFloat() - 0.5f) * 1.6f
                val jitterL = (leafRnd.nextFloat() - 0.5f) * 0.12f
                val hue = (species.leafHue + (leafRnd.nextFloat() - 0.5f) * 22f + 360f) % 360f
                // outer leaves a touch lighter and yellower, inner ones deeper green
                val outer = dy[k] < 0f
                val l = (if (outer) 0.44f else 0.36f) + jitterL
                day[k] = Color.hsl(hue, (species.leafSat + if (outer) 0.04f else -0.04f).coerceIn(0f, 1f), l.coerceIn(0.1f, 0.8f), 0.92f)
                night[k] = Color.hsl(hue, species.leafSat * 0.8f, (l - 0.15f).coerceIn(0.08f, 0.6f), 0.92f)
                sc[k] = 0.7f + leafRnd.nextFloat() * 0.6f
                k++
            }
        }
        val bloomHue = species.bloomHue
        val bNode = ArrayList<Int>(); val bdx = ArrayList<Float>(); val bdy = ArrayList<Float>()
        if (bloomHue != null) {
            val bloomRnd = Random(seed * 13 + 3)
            tips.forEach { t ->
                // dense bloomers carry up to two flowers per tip
                repeat(if (species.bloomDensity > 0.85f) 2 else 1) {
                    if (bloomRnd.nextFloat() < species.bloomDensity) {
                        bNode.add(t)
                        bdx.add((bloomRnd.nextFloat() - 0.5f) * 1.6f)
                        bdy.add((bloomRnd.nextFloat() - 0.5f) * 1.6f)
                    }
                }
            }
        }
        return TreeModel(
            depth, parents.size, parents.toIntArray(), levels.toIntArray(), rel.toFloatArray(), lens.toFloatArray(), widths.toFloatArray(),
            nLeaves, leafNode, dx, dy, sc, (0 until nLeaves).sortedBy { ey0(it, dy) }.toIntArray(),
            day.requireNoNulls(), night.requireNoNulls(),
            bNode.size, bNode.toIntArray(), bdx.toFloatArray(), bdy.toFloatArray(),
            Color.hsl(bloomHue ?: 0f, species.bloomSat, species.bloomLight), Color.hsl(bloomHue ?: 0f, species.bloomSat, species.bloomLight * 0.7f),
            Color.hsl(species.trunkHue, 0.35f, 0.28f), Color.hsl(species.trunkHue, 0.35f, 0.18f),
            Color.hsl(species.trunkHue, 0.30f, 0.17f), Color.hsl(species.trunkHue, 0.30f, 0.10f),
            Color.hsl(species.trunkHue, 0.30f, 0.45f, 0.7f), Color.hsl(species.trunkHue, 0.30f, 0.28f, 0.6f),
            Color.hsl(species.bloomEyeHue ?: (bloomHue ?: 0f), 0.85f, if (species.bloomEyeHue != null) 0.55f else species.bloomLight * 0.6f),
            Color.hsl(species.bloomEyeHue ?: (bloomHue ?: 0f), 0.85f, 0.35f),
        )
    }
}

private fun DrawScope.drawSeedling(base: Offset, height: Float, t: Float, sway: Float) {
    // mound of soil
    drawOval(
        Color(0xFF6B4630),
        topLeft = Offset(base.x - height * 0.12f, base.y - height * 0.03f),
        size = androidx.compose.ui.geometry.Size(height * 0.24f, height * 0.06f),
    )
    if (t < 0.3f) {
        drawOval(
            Color(0xFF9C6B3F),
            topLeft = Offset(base.x - height * 0.025f, base.y - height * 0.05f),
            size = androidx.compose.ui.geometry.Size(height * 0.05f, height * 0.035f),
        )
        return
    }
    val stemH = height * 0.14f * t
    val tip = Offset(base.x + sway * stemH * 0.6f, base.y - stemH)
    val path = Path().apply {
        moveTo(base.x, base.y - height * 0.02f)
        quadraticTo(base.x - stemH * 0.15f, base.y - stemH * 0.5f, tip.x, tip.y)
    }
    drawPath(path, Color(0xFF5BBF6A), style = androidx.compose.ui.graphics.drawscope.Stroke(width = height * 0.012f, cap = StrokeCap.Round))
    val leaf = height * 0.035f * t
    drawOval(Color(0xFF6FD07E), topLeft = Offset(tip.x - leaf * 1.8f, tip.y - leaf * 0.6f), size = androidx.compose.ui.geometry.Size(leaf * 1.8f, leaf))
    drawOval(Color(0xFF4FB560), topLeft = Offset(tip.x, tip.y - leaf * 0.8f), size = androidx.compose.ui.geometry.Size(leaf * 1.8f, leaf))
}

private fun DrawScope.drawConifer(species: TreeSpecies, g: Float, base: Offset, height: Float, sway: Float, night: Boolean, snow: Float = 0f) {
    val h = height * (0.3f + 0.6f * g)
    val trunkW = height * (0.02f + 0.02f * g)
    drawLine(Color.hsl(species.trunkHue, 0.35f, 0.25f), base, Offset(base.x, base.y - h * 0.25f), trunkW, StrokeCap.Round)
    val tiers = 3 + (3 * g).toInt()
    val s = snow.coerceIn(0f, 1f)
    for (i in 0 until tiers) {
        val f = i / tiers.toFloat()
        val tierBase = base.y - h * (0.15f + 0.75f * f)
        val w = h * 0.42f * (1f - f * 0.75f)
        val topY = tierBase - h * 0.32f
        val lean = sway * h * 0.08f * (0.3f + f)
        val path = Path().apply {
            moveTo(base.x - w / 2 + lean * 0.5f, tierBase)
            lineTo(base.x + w / 2 + lean * 0.5f, tierBase)
            lineTo(base.x + lean, topY)
            close()
        }
        drawPath(path, Color.hsl(species.leafHue, species.leafSat, (if (night) 0.18f else 0.30f) + f * 0.08f))
        // shade the right half of each tier, as if the sun were on the left
        val shade = Path().apply {
            moveTo(base.x + lean, topY)
            lineTo(base.x + w / 2 + lean * 0.5f, tierBase)
            lineTo(base.x + lean * 0.5f + w * 0.05f, tierBase)
            close()
        }
        drawPath(shade, Color.Black.copy(alpha = 0.16f))
        // a few needle highlights along the lit edge
        drawLine(Color.hsl(species.leafHue, species.leafSat, (if (night) 0.3f else 0.46f)).copy(alpha = 0.7f),
            Offset(base.x + lean, topY + h * 0.03f), Offset(base.x - w * 0.34f + lean * 0.5f, tierBase - h * 0.02f), strokeWidth = h * 0.008f, cap = StrokeCap.Round)
        if (s > 0.02f) {
            // a lighter snow cap sitting on the upper half of each tier
            val snowPath = Path().apply {
                moveTo(base.x - w * 0.28f + lean * 0.5f, tierBase - h * 0.16f)
                lineTo(base.x + w * 0.28f + lean * 0.5f, tierBase - h * 0.16f)
                lineTo(base.x + lean, topY)
                close()
            }
            drawPath(snowPath, Color.White.copy(alpha = 0.8f * s))
        }
    }
}

/** Warm autumn leaf colours, blended in as the season turns. */
private val AUTUMN_LEAF = arrayOf(
    Color(0xFFE2711D), Color(0xFFD1410C), Color(0xFFF2B707), Color(0xFFB5641E), Color(0xFFC0392B), Color(0xFFE8A33D),
)


/** A tree as the phone sends it: the first 3 bytes of its seed, as 6 hex characters. */
internal class WatchTree(seedHex: String?) {
    private val bytes = seedHex?.takeIf { it.length >= 6 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
        ?.take(6)?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()
    val species: TreeSpecies = bytes?.let { Species.fromSeed(it) } ?: Species.classic[0]
    /** The phone draws a planted tree with this seed. */
    val drawSeed: Int = seedHex?.take(6)?.toIntOrNull(16) ?: 0
}
