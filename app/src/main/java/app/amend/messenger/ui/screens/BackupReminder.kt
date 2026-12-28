package app.amend.messenger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.amend.messenger.core.nostr.KeyPair
import app.amend.messenger.ui.Text
import app.amend.messenger.util.AppVisibility
import app.amend.messenger.util.KeyBackup
import app.amend.messenger.util.SensitiveClipboard
import app.amend.messenger.util.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Once per identity: without a backup key a lost phone means a lost identity, so amend offers
 * to keep it in the phone's password manager. The key itself is never shown here.
 */
@Composable
fun BackupReminder(keys: KeyPair) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<KeyBackup.Saved?>(null) }
    LaunchedEffect(Unit) {
        if (KeyBackup.reminded(context)) return@LaunchedEffect
        delay(2_500) // let the first screen settle
        while (AppVisibility.openPeer != null) delay(1_000) // not over a chat
        open = true
    }
    if (!open) return
    val close = { KeyBackup.setReminded(context); open = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Save your backup key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (result) {
                    KeyBackup.Saved.YES -> Text("Saved in your password manager")
                    KeyBackup.Saved.FAILED -> Text("Your password manager couldn't save it. Copy the key and keep it somewhere safe.")
                    else -> {
                        Text("amend has no account and no password reset. If you lose this phone, your backup key is the only way to get your identity back.")
                        Text("You can keep it in your phone's password manager, such as Google Password Manager. Anyone who gets into that account can use your amend identity, so protect it well.")
                        Text(
                            "You can also do this later: Settings → Privacy & security → Backup key.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (result) {
                KeyBackup.Saved.YES -> TextButton(onClick = close) { Text("Done") }
                KeyBackup.Saved.FAILED -> TextButton(onClick = {
                    SensitiveClipboard.copySecret(context, "amend backup key", keys.nsec)
                    close()
                }) { Text("Copy backup key") }
                else -> TextButton(enabled = !busy, onClick = {
                    val activity = context.findActivity() ?: return@TextButton
                    KeyBackup.setReminded(context)
                    busy = true
                    scope.launch {
                        result = KeyBackup.save(activity, keys)
                        busy = false
                    }
                }) { Text("Save to password manager") }
            }
        },
        dismissButton = {
            if (result != KeyBackup.Saved.YES) TextButton(onClick = close) { Text("Not now") }
        },
    )
}
