package app.amend.messenger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How message bubbles are cut. */
enum class BubbleStyle { ROUND, PILL, SHARP, LEAF, ARCH, PETAL, TAG }

/** How cards are drawn. */
enum class CardStyle { GLASS, OUTLINED, FRAMED, SOFT, SNOWCAP }

/** The faint pattern behind chats. */
enum class Pattern { NONE, WEBS, STARS8, MANDALA, SNOWFLAKES, CONFETTI, PETALS, WAVES, RAYS, MAPLE, SPARKLES, CONSTELLATIONS, HEARTS, GRID }

/** What drifts over the whole app (off in Efficiency mode, lite animations, or when the user turns effects off). */
enum class Ambience { NONE, BATS, LANTERNS, EMBERS, SNOW, FIREWORKS, PETALS, BUBBLES, GLOW, LEAVES, SPARKLES, STARS, HEARTS }

/** What decorates the sky at the top of the home and chat screens. */
enum class Garland { NONE, PUMPKINS, LANTERNS, MARIGOLD, LIGHTS, STREAMERS, BLOSSOM, GULLS, BIRDS, LEAVES, HEARTS }

/**
 * Everything a theme changes besides its accent colours: backgrounds and surfaces, how round
 * things are, the shape of message bubbles and cards, the pattern behind chats, what drifts
 * over the app, and how the sky at the top looks.
 */
class ThemeLook(
    val darkBg: Color,
    val darkSurface: Color,
    val lightBg: Color,
    val lightSurface: Color,
    /** The medium corner radius; small and large follow from it. */
    val corner: Dp,
    val bubble: BubbleStyle,
    val card: CardStyle,
    val pattern: Pattern,
    val ambience: Ambience,
    val garland: Garland,
    /** Laid over the sky's own colours (its alpha says how strongly). */
    val skyTint: Color,
    /** A second, decorative colour: gold trims, lantern light… */
    val ornament: Color,
    val hillDay: Color,
    val hillNight: Color,
    /** The sky stays dark all day (Midnight). */
    val alwaysNight: Boolean = false,
)

internal object Looks {
    val forest = ThemeLook(
        darkBg = Color(0xFF06140E), darkSurface = Color(0xFF0D2219), lightBg = Color(0xFFF2FAF4), lightSurface = Color.White,
        corner = 20.dp, bubble = BubbleStyle.ROUND, card = CardStyle.GLASS, pattern = Pattern.NONE,
        ambience = Ambience.NONE, garland = Garland.NONE, skyTint = Color.Transparent, ornament = Color(0xFFFFC145),
        hillDay = Color(0xFF66C47A), hillNight = Color(0xFF0F2E21),
    )
    val halloween = ThemeLook(
        darkBg = Color(0xFF110912), darkSurface = Color(0xFF1F1221), lightBg = Color(0xFFFFF3E8), lightSurface = Color(0xFFFFFAF4),
        corner = 12.dp, bubble = BubbleStyle.TAG, card = CardStyle.FRAMED, pattern = Pattern.WEBS,
        ambience = Ambience.BATS, garland = Garland.PUMPKINS, skyTint = Color(0x8C3A1450), ornament = Color(0xFFFF7A1A),
        hillDay = Color(0xFF3B2A3F), hillNight = Color(0xFF1A0F1C),
    )
    val eid = ThemeLook(
        darkBg = Color(0xFF03151A), darkSurface = Color(0xFF0A262B), lightBg = Color(0xFFF2FAF6), lightSurface = Color(0xFFFFFEF8),
        corner = 22.dp, bubble = BubbleStyle.ARCH, card = CardStyle.FRAMED, pattern = Pattern.STARS8,
        ambience = Ambience.LANTERNS, garland = Garland.LANTERNS, skyTint = Color(0x5C0B5A54), ornament = Color(0xFFD4AF37),
        hillDay = Color(0xFF2E8C6E), hillNight = Color(0xFF0B2E2A),
    )
    val puja = ThemeLook(
        darkBg = Color(0xFF190706), darkSurface = Color(0xFF2A0E0B), lightBg = Color(0xFFFFF5EA), lightSurface = Color(0xFFFFFCF6),
        corner = 18.dp, bubble = BubbleStyle.LEAF, card = CardStyle.FRAMED, pattern = Pattern.MANDALA,
        ambience = Ambience.EMBERS, garland = Garland.MARIGOLD, skyTint = Color(0x52C2410C), ornament = Color(0xFFF2B705),
        hillDay = Color(0xFF7BA84A), hillNight = Color(0xFF2A160B),
    )
    val christmas = ThemeLook(
        darkBg = Color(0xFF08111A), darkSurface = Color(0xFF111F2B), lightBg = Color(0xFFF3F7FB), lightSurface = Color.White,
        corner = 20.dp, bubble = BubbleStyle.ROUND, card = CardStyle.SNOWCAP, pattern = Pattern.SNOWFLAKES,
        ambience = Ambience.SNOW, garland = Garland.LIGHTS, skyTint = Color(0x4D1A3B5C), ornament = Color(0xFFE8B923),
        hillDay = Color(0xFFF4F8FC), hillNight = Color(0xFFD6E2EE),
    )
    val newYear = ThemeLook(
        darkBg = Color(0xFF0A0714), darkSurface = Color(0xFF161026), lightBg = Color(0xFFF8F5FF), lightSurface = Color.White,
        corner = 24.dp, bubble = BubbleStyle.PILL, card = CardStyle.FRAMED, pattern = Pattern.CONFETTI,
        ambience = Ambience.FIREWORKS, garland = Garland.STREAMERS, skyTint = Color(0x6B2A1452), ornament = Color(0xFFE2B007),
        hillDay = Color(0xFF3E2C66), hillNight = Color(0xFF140E26), alwaysNight = true,
    )
    val sakura = ThemeLook(
        darkBg = Color(0xFF170B11), darkSurface = Color(0xFF26141D), lightBg = Color(0xFFFFF4F7), lightSurface = Color.White,
        corner = 26.dp, bubble = BubbleStyle.PETAL, card = CardStyle.SOFT, pattern = Pattern.PETALS,
        ambience = Ambience.PETALS, garland = Garland.BLOSSOM, skyTint = Color(0x40FF9EC4), ornament = Color(0xFFFFB7D0),
        hillDay = Color(0xFF8FCB8F), hillNight = Color(0xFF26201F),
    )
    val ocean = ThemeLook(
        darkBg = Color(0xFF03121A), darkSurface = Color(0xFF09222F), lightBg = Color(0xFFEEF8FC), lightSurface = Color.White,
        corner = 26.dp, bubble = BubbleStyle.PILL, card = CardStyle.GLASS, pattern = Pattern.WAVES,
        ambience = Ambience.BUBBLES, garland = Garland.GULLS, skyTint = Color(0x330C7C96), ornament = Color(0xFF7FE3F0),
        hillDay = Color(0xFF1E9CB8), hillNight = Color(0xFF07364A),
    )
    val sunset = ThemeLook(
        darkBg = Color(0xFF170B09), darkSurface = Color(0xFF261511), lightBg = Color(0xFFFFF5EE), lightSurface = Color.White,
        corner = 20.dp, bubble = BubbleStyle.ROUND, card = CardStyle.SOFT, pattern = Pattern.RAYS,
        ambience = Ambience.GLOW, garland = Garland.BIRDS, skyTint = Color(0x73E8603C), ornament = Color(0xFFFFB347),
        hillDay = Color(0xFF7A3B2E), hillNight = Color(0xFF2A1210),
    )
    val autumn = ThemeLook(
        darkBg = Color(0xFF130C05), darkSurface = Color(0xFF22170C), lightBg = Color(0xFFFCF5EA), lightSurface = Color(0xFFFFFDF8),
        corner = 16.dp, bubble = BubbleStyle.LEAF, card = CardStyle.OUTLINED, pattern = Pattern.MAPLE,
        ambience = Ambience.LEAVES, garland = Garland.LEAVES, skyTint = Color(0x40C77A2A), ornament = Color(0xFFD9822B),
        hillDay = Color(0xFFC7863F), hillNight = Color(0xFF2E1D0C),
    )
    val lavender = ThemeLook(
        darkBg = Color(0xFF0F0B17), darkSurface = Color(0xFF1B1527), lightBg = Color(0xFFF7F4FD), lightSurface = Color.White,
        corner = 24.dp, bubble = BubbleStyle.PETAL, card = CardStyle.SOFT, pattern = Pattern.SPARKLES,
        ambience = Ambience.SPARKLES, garland = Garland.NONE, skyTint = Color(0x4D8C6CD9), ornament = Color(0xFFE6C9FF),
        hillDay = Color(0xFF9B87C9), hillNight = Color(0xFF221A33),
    )
    val midnight = ThemeLook(
        darkBg = Color(0xFF04071A), darkSurface = Color(0xFF0C1230), lightBg = Color(0xFFF1F4FF), lightSurface = Color.White,
        corner = 18.dp, bubble = BubbleStyle.ROUND, card = CardStyle.GLASS, pattern = Pattern.CONSTELLATIONS,
        ambience = Ambience.STARS, garland = Garland.NONE, skyTint = Color(0x401A237E), ornament = Color(0xFFBFD0FF),
        hillDay = Color(0xFF1B2452), hillNight = Color(0xFF0A0F2B), alwaysNight = true,
    )
    val rose = ThemeLook(
        darkBg = Color(0xFF15080C), darkSurface = Color(0xFF241016), lightBg = Color(0xFFFFF4F5), lightSurface = Color.White,
        corner = 22.dp, bubble = BubbleStyle.PETAL, card = CardStyle.FRAMED, pattern = Pattern.HEARTS,
        ambience = Ambience.HEARTS, garland = Garland.HEARTS, skyTint = Color(0x47C0325B), ornament = Color(0xFFE8B4A0),
        hillDay = Color(0xFFB5607A), hillNight = Color(0xFF2A1118),
    )
    val graphite = ThemeLook(
        darkBg = Color(0xFF0D0E0E), darkSurface = Color(0xFF181A1A), lightBg = Color(0xFFF3F3F1), lightSurface = Color.White,
        corner = 6.dp, bubble = BubbleStyle.SHARP, card = CardStyle.OUTLINED, pattern = Pattern.GRID,
        ambience = Ambience.NONE, garland = Garland.NONE, skyTint = Color(0x99808585), ornament = Color(0xFFB8C0BC),
        hillDay = Color(0xFF6B706E), hillNight = Color(0xFF1E2121),
    )
}

/**
 * The brand colours that screens draw with directly (buttons, gradients, highlights). They
 * follow the chosen theme, so a theme reaches every screen, not only Material components.
 */
object Brand {
    private val t get() = AppThemes.current
    private val accent: Color get() = lerp(t.accentLight, t.accentDark, 0.5f)
    val leaf: Color get() = if (t.isDefault) Color(0xFF2BB673) else accent
    val leafBright: Color get() = if (t.isDefault) Color(0xFF5BE39B) else t.accentDark
    val moss: Color get() = if (t.isDefault) Color(0xFF1C7A4E) else t.accentLight
    val leafDeep: Color get() = if (t.isDefault) Color(0xFF1C9A62) else lerp(t.accentLight, accent, 0.5f)
    val night: Color get() = t.look.darkBg
    val nightSurface: Color get() = t.look.darkSurface
    /** Dark tinted surfaces (cards on dark backgrounds, received bubbles). */
    val deep: Color get() = if (t.isDefault) Color(0xFF0F2E21) else lerp(t.look.darkSurface, accent, 0.14f)
    val deeper: Color get() = if (t.isDefault) Color(0xFF123526) else lerp(t.look.darkSurface, accent, 0.18f)
    val deepest: Color get() = if (t.isDefault) Color(0xFF1B3A2D) else lerp(t.look.darkSurface, accent, 0.24f)
    val ornament: Color get() = t.look.ornament
}
