package app.amend.messenger.ui.screens

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.amend.messenger.ui.Text
import app.amend.messenger.ui.components.GlassCard
import app.amend.messenger.ui.components.InfoTitle
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.util.Premium
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A sticker pack drawn for amend. Its pictures ship inside the app; owning it unlocks sending. */
class StickerPack(val id: String, val productId: String, val title: String, val emoji: String, val description: String) {
    private val dir get() = "stickers/$id"
    fun files(context: Context): List<String> =
        runCatching { context.assets.list(dir)?.filter { it.endsWith(".webp") }?.sorted()?.map { "$dir/$it" } }.getOrNull() ?: emptyList()
}

object StickerPacks {
    val all = listOf(
        StickerPack(
            "christmas", Premium.CHRISTMAS_2026, "Mendy's Christmas", "🎄",
            "12 stickers of Mendy, amend's little leaf, drawn only for amend. Buy once, keep forever.",
        ),
    )
}

private suspend fun loadSticker(context: Context, path: String): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
}

@Composable
private fun StickerImage(path: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val img by produceState<ImageBitmap?>(null, path) { value = loadSticker(context, path) }
    Box(modifier, contentAlignment = Alignment.Center) {
        img?.let { Image(it, contentDescription = "Sticker", modifier = Modifier.fillMaxSize()) }
    }
}

/** The pack's buy button, or why it can't be bought here. */
@Composable
private fun BuyRow(pack: StickerPack) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val status by Premium.status.collectAsStateWithLifecycle()
    val prices by Premium.prices.collectAsStateWithLifecycle()
    val price = prices[pack.productId].orEmpty()
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            status == Premium.Status.UNAVAILABLE -> Text(
                "Buying needs amend from Google Play, signed in to a Google account.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            price.isBlank() -> Text(
                if (status == Premium.Status.CONNECTING) "Connecting to Google Play…" else "Not available to buy yet. Try again later.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> Button(
                onClick = {
                    haptics.tap()
                    var c: Context? = context
                    while (c is android.content.ContextWrapper && c !is Activity) c = c.baseContext
                    val activity = c as? Activity
                    failed = activity == null || !Premium.buy(activity, pack.productId)
                },
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            ) { Text("Buy once · $price", fontWeight = FontWeight.Bold) }
        }
        if (failed) Text("Couldn't open Google Play. Try again in a moment.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/**
 * The sticker sheet in a chat: every pack, its stickers, and a buy button for packs not owned yet.
 * Anyone can see a pack; only an owned pack's stickers can be sent. Friends always see stickers
 * you send them, whether or not they own the pack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerSheet(onSend: (ByteArray) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val owned by Premium.owned.collectAsStateWithLifecycle()
    var packIndex by remember { mutableStateOf(0) }
    val pack = StickerPacks.all[packIndex]
    val files = remember(pack.id) { pack.files(context) }
    val unlocked = pack.productId in owned
    LaunchedEffect(Unit) { Premium.refresh() }
    var sending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sending) {
        val path = sending ?: return@LaunchedEffect
        val bytes = withContext(Dispatchers.IO) { runCatching { context.assets.open(path).use { it.readBytes() } }.getOrNull() }
        sending = null
        if (bytes != null) { onSend(bytes); onDismiss() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StickerPacks.all.forEachIndexed { i, p ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (i == packIndex) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { haptics.tick(); packIndex = i }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) { Text(p.emoji + " " + p.title, style = MaterialTheme.typography.labelLarge) }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!unlocked) {
                Text(pack.description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                BuyRow(pack)
                Spacer(Modifier.height(8.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().height(320.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(files) { path ->
                    Box(
                        Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = unlocked && sending == null) { haptics.success(); sending = path },
                        contentAlignment = Alignment.Center,
                    ) {
                        StickerImage(path, Modifier.fillMaxSize().padding(4.dp).alpha(if (unlocked) 1f else 0.55f))
                        if (!unlocked) Icon(
                            Icons.Rounded.Lock, contentDescription = null,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp)
                                .clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** You → Appearance: the sticker packs, what they cost, and "Restore purchases". */
@Composable
fun StickerStoreCard() {
    val context = LocalContext.current
    val owned by Premium.owned.collectAsStateWithLifecycle()
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoTitle(
                "Sticker packs",
                info = "Premium sticker packs drawn only for amend. Each pack is a one-time purchase through Google Play: pay once, keep it forever, on every phone with the same Google account. " +
                    "Google Play handles the payment; amend only learns which packs you own.",
                style = MaterialTheme.typography.titleMedium,
            )
            StickerPacks.all.forEach { pack ->
                val files = remember(pack.id) { pack.files(context) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    files.take(4).forEach { StickerImage(it, Modifier.size(64.dp)) }
                }
                Text(pack.emoji + " " + pack.title, style = MaterialTheme.typography.titleSmall)
                if (pack.productId in owned) Text("Yours to keep. Find it under + in any chat.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                else {
                    Text(pack.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BuyRow(pack)
                }
            }
            TextButton(onClick = { Premium.refresh() }) { Text("Restore purchases") }
        }
    }
}
