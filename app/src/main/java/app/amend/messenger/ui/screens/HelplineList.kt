package app.amend.messenger.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.amend.messenger.data.EmergencyNumbers
import app.amend.messenger.data.Helplines
import app.amend.messenger.ui.Text
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.ui.theme.Brand
import app.amend.messenger.util.EcoWeather

/**
 * The last step of "Feeling low?": a plain list of numbers for the person's country, each with
 * a short description. One tap opens the dialer with the number filled in, like the emergency
 * call in SOS. Nothing else happens here, and nothing is recorded or sent anywhere.
 */
@Composable
fun HelplineList() {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val country = remember { runCatching { EcoWeather.country(context) }.getOrNull()?.takeIf { it.isNotBlank() } }
    val emergency = remember(country) { EmergencyNumbers.forCountry(country) }
    val lines = remember(country) { Helplines.forCountry(country) }
    val countryName = remember(country) { Helplines.countryName(country) }

    fun open(action: String, uri: String) {
        haptics.tap()
        // ACTION_DIAL only fills the number in: the call is the person's own choice
        runCatching { context.startActivity(Intent(action, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun dial(number: String) = open(Intent.ACTION_DIAL, "tel:" + Uri.encode(number))

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("You can talk to someone here. Tap a number to call.", style = MaterialTheme.typography.bodyMedium)
        Text(if (countryName != null) "Support in $countryName" else "Support near you", style = MaterialTheme.typography.titleSmall)
        lines.forEach { h ->
            NumberRow(
                name = h.name,
                about = listOfNotNull(h.about, h.hours, if (h.text) "You can also send a text message" else null),
                number = h.shown,
                onClick = { dial(h.dial) },
            )
        }
        NumberRow(
            name = "Emergency number",
            about = listOf("If you might act on thoughts of ending your life, or you're in danger now, call emergency services."),
            number = emergency,
            background = MaterialTheme.colorScheme.errorContainer,
            color = MaterialTheme.colorScheme.onErrorContainer,
            numberColor = MaterialTheme.colorScheme.onErrorContainer,
            onClick = { dial(emergency) },
        )
        OutlinedButton(
            onClick = { open(Intent.ACTION_VIEW, Helplines.directoryUrl(country)) },
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (lines.isEmpty()) "Find a free helpline near you" else "More helplines (Find A Helpline)")
        }
        Text(
            "Your country comes from your weather location, or your phone's network if that's off. Helplines answer in confidence; amend never sees who you call.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NumberRow(
    name: String,
    about: List<String>,
    number: String,
    background: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    numberColor: Color = Brand.leaf,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(background)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.labelLarge, color = color)
            about.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = color) }
        }
        Spacer(Modifier.width(10.dp))
        Text("📞 " + number, style = MaterialTheme.typography.labelLarge, color = numberColor)
    }
}
