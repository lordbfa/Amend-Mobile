package app.amend.wear

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shown until a phone has linked with this watch: a QR code to scan with amend on the phone.
 * [qr] lets screenshots and tests pass a code without a Wear OS connection.
 */
@Composable
internal fun PairScreen(qr: Bitmap? = null) {
    val context = LocalContext.current
    var code by remember { mutableStateOf(qr) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (code == null) {
            code = runCatching {
                val text = WatchPairing.qrText(context)
                withContext(Dispatchers.Default) { WatchPairing.qrBitmap(text, 220) }
            }.getOrNull()
            failed = code == null
        }
    }
    val list = rememberScalingLazyListState()
    Scaffold(positionIndicator = { PositionIndicator(list) }, modifier = Modifier.background(Amend.Bg)) {
        ScalingLazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().background(Amend.Bg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Text("Link your phone", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Amend.Text, modifier = Modifier.padding(top = 18.dp)) }
            item {
                Box(
                    Modifier.size(132.dp).clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color.White).padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val b = code
                    when {
                        b != null -> Image(b.asImageBitmap(), contentDescription = "Link code", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
                        failed -> Text("Couldn't make a code. Is the watch connected to your phone?", fontSize = 11.sp, color = androidx.compose.ui.graphics.Color.Black, textAlign = TextAlign.Center)
                        else -> CircularProgressIndicator(indicatorColor = Amend.Green)
                    }
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                    Text("On your phone, open amend and tap the scan button, then point it here.", fontSize = 12.sp, color = Amend.Muted, textAlign = TextAlign.Center)
                }
            }
            item {
                Text("Your key stays on your phone. The watch only gets what you choose to show.", fontSize = 10.sp, color = Amend.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}
