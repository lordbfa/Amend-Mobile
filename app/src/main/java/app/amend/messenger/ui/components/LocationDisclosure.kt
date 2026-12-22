package app.amend.messenger.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.amend.messenger.ui.Text

/**
 * Google Play's Prominent Disclosure for location: before Android's own permission prompt,
 * amend says in its own words what location data it collects, what for, who receives it, and
 * that it is also used while amend is closed. The prompt only appears after "Agree".
 *
 * Every place that asks for location goes through this:
 *   val locationAsk = rememberLocationAsk()
 *   locationAsk.ask { launcher.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
 */
class LocationAsk internal constructor() {
    internal var pending by mutableStateOf<(() -> Unit)?>(null)
    internal var background by mutableStateOf(false)

    /** Show the disclosure, then (on "Agree") run [request], which opens Android's prompt. */
    fun ask(request: () -> Unit) { background = false; pending = request }

    /** The same, before asking for "Allow all the time". */
    fun askBackground(request: () -> Unit) { background = true; pending = request }
}

@Composable
fun rememberLocationAsk(onDeclined: () -> Unit = {}): LocationAsk {
    val ask = remember { LocationAsk() }
    val request = ask.pending
    if (request != null) {
        val decline = { ask.pending = null; onDeclined() }
        AlertDialog(
            onDismissRequest = decline,
            title = { Text(if (ask.background) "📍 Location while amend is closed" else "📍 How amend uses your location") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (ask.background) "amend collects your phone's location also when the app is closed or not in use, for these features:"
                        else "amend collects your phone's location (precise or approximate) for these features, including when the app is closed or not in use:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LOCATION_USES.forEach { (title, body) ->
                        Column {
                            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(body, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        "amend never sells your location or uses it for ads or analytics. You can turn location off at any time in Android settings.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (ask.background) {
                        Text("On the next screen, choose \"Allow all the time\".", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { ask.pending = null; request() }) { Text("Agree") } },
            dismissButton = { TextButton(onClick = decline) { Text("No thanks") } },
        )
    }
    return ask
}

private val LOCATION_USES = listOf(
    "SOS" to "When you start an SOS, your live location is sent, end-to-end encrypted, to the people you chose until you stop it, even while amend is closed or your phone is locked.",
    "Sharing your location in a chat" to "Only when you choose to share it, once or live for the time you pick, end-to-end encrypted, to that chat. Live sharing goes on while amend is closed until the time is up or you stop it.",
    "Weather and eco alerts" to "Your area, rounded to about 1 km, is sent to MET Norway and Open-Meteo to get forecasts and alerts. With alerts on, this is checked every few hours in the background, also while amend is closed.",
    "Eco map" to "Your area is used to ask amend's relays for eco reports near you. A report you post shows the spot you pick on the public map.",
    "Offline mesh" to "Android needs location permission to find nearby phones over Bluetooth. amend doesn't record or send your location for the mesh.",
)
