package app.amend.wear

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

/** amend's own forest look (the phone app's default "Forest" theme), made for a watch. */
internal object Amend {
    // Wear OS quality guidelines: every screen sits on pure black (saves power on OLED watches)
    val Bg = Color.Black
    val Surface = Color(0xFF0D2219)
    val SurfaceHigh = Color(0xFF143326)
    val Green = Color(0xFF2BB673)
    val Mint = Color(0xFF7BF0B0)
    val Leaf = Color(0xFF178A52)
    val Trunk = Color(0xFF8A5A3B)
    val Hill = Color(0xFF0F2E21)
    val HillLight = Color(0xFF1C4A33)
    val Sun = Color(0xFFFFC145)
    val Track = Color(0xFF1B3A2B)
    val Text = Color(0xFFEAF7EF)
    val Muted = Color(0xFF9DB5A7)
}

@Composable
internal fun AmendWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = Colors(
            primary = Amend.Green,
            primaryVariant = Amend.Leaf,
            secondary = Amend.Mint,
            secondaryVariant = Amend.Leaf,
            background = Amend.Bg,
            surface = Amend.Surface,
            onPrimary = Color.White,
            onSecondary = Amend.Bg,
            onBackground = Amend.Text,
            onSurface = Amend.Text,
            onSurfaceVariant = Amend.Muted,
        ),
        content = content,
    )
}
