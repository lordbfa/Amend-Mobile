package app.amend.wear

import android.app.RemoteInput
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.launch

@Composable
internal fun ChatListScreen(state: WatchState?, onOpen: (String) -> Unit) {
    val list = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(list) }, modifier = Modifier.background(Amend.Bg)) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxSize().background(Amend.Bg)) {
            item { ListHeader { Text("Chats", fontWeight = FontWeight.Bold, color = Amend.Green) } }
            if (state == null || state.chats.isEmpty()) {
                item { Hint(if (state == null) "Open amend on your phone to connect this watch." else "No chats yet. Start one on your phone.") }
            } else {
                items(state.chats, key = { it.peer }) { c -> ChatChip(c) { onOpen(c.peer) } }
                item { Hint("🔒 Your key stays on your phone") }
            }
        }
    }
}

private val QuickReplies = listOf("👍", "On my way", "Call you later", "Thanks! 💚")

@Composable
internal fun ThreadScreen(state: WatchState?, peer: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chat = state?.chats?.firstOrNull { it.peer == peer }
    val messages = chat?.messages ?: emptyList()
    val list = rememberScalingLazyListState(initialCenterItemIndex = messages.size)

    LaunchedEffect(peer) {
        WatchStore.markReadLocally(peer)
        runCatching { PhoneLink.markRead(context, peer) }
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        WatchStore.addPending(peer, t)
        scope.launch {
            val ok = runCatching { PhoneLink.reply(context, peer, t) }.getOrDefault(false)
            if (!ok) Toast.makeText(context, "Phone not reachable — reply not sent", Toast.LENGTH_SHORT).show()
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        RemoteInput.getResultsFromIntent(data)?.getCharSequence("reply")?.toString()?.let(::send)
    }

    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(list) }, modifier = Modifier.background(Amend.Bg)) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxSize().background(Amend.Bg)) {
            item { ListHeader { Text(chat?.name ?: "Chat", maxLines = 1, overflow = TextOverflow.Ellipsis, color = Amend.Green) } }
            if (chat?.messages == null) {
                item { Hint("Open this chat on your phone to see older messages.") }
            }
            items(messages, key = { it.id }) { m -> Bubble(m) }
            item {
                Chip(
                    onClick = {
                        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(RemoteInput.Builder("reply").setLabel("Reply").build()))
                        voice.launch(intent)
                    },
                    label = { Text("Reply") },
                    secondaryLabel = { Text("Speak, type or emoji") },
                    colors = ChipDefaults.primaryChipColors(backgroundColor = Amend.Green),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
            items(QuickReplies) { q ->
                CompactChip(onClick = { send(q) }, label = { Text(q) }, colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface))
            }
        }
    }
}

@Composable
private fun Bubble(m: WatchMessage) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.me) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 170.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (m.me) Amend.Leaf else Amend.Surface)
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Text(m.text, fontSize = 14.sp, color = Color.White)
            if (m.pending) Text("Sending…", fontSize = 10.sp, color = Amend.Muted, textAlign = TextAlign.End)
        }
    }
}
