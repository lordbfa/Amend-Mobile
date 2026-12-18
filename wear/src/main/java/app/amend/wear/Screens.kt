package app.amend.wear

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import java.util.Locale

private fun fmt(n: Int) = String.format(Locale.US, "%,d", n)

@Composable
internal fun HomeScreen(
    state: WatchState?,
    onForest: () -> Unit,
    onSteps: () -> Unit,
    onChats: () -> Unit,
    onOpenChat: (String) -> Unit,
    onUnlink: () -> Unit = {},
) {
    val list = rememberScalingLazyListState()
    var askUnlink by remember { mutableStateOf(false) }
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(list) },
        modifier = Modifier.background(Amend.Bg),
    ) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxSize().background(Amend.Bg)) {
            item { Brand() }
            if (state == null) {
                item { GrowingTree(0.05f, null, 0, Modifier.fillMaxWidth().height(70.dp)) }
                item { Hint("Linked. Waiting for your phone — keep amend on it and the watch close by.") }
                item {
                    Chip(
                        onClick = { if (askUnlink) onUnlink() else askUnlink = true },
                        label = { Text(if (askUnlink) "Tap again to unlink" else "Unlink this watch") },
                        icon = { Emoji("🔗") },
                        colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                return@ScalingLazyColumn
            }
            item { NextTreeCard(state, onForest) }
            if (state.stepsEnabled) item { StepsChip(state, onSteps) }
            item { ForestChip(state, onForest) }
            val unread = state.chats.sumOf { it.unread }
            item {
                Chip(
                    onClick = onChats,
                    label = { Text("Chats") },
                    secondaryLabel = { Text(if (unread > 0) "$unread unread" else "${state.chats.size} conversations") },
                    icon = { Emoji("💬") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.chats.isNotEmpty()) {
                item { ListHeader { Text("Recent", color = Amend.Muted) } }
                items(state.chats.take(3), key = { it.peer }) { c -> ChatChip(c) { onOpenChat(c.peer) } }
            }
            item {
                Chip(
                    onClick = { if (askUnlink) onUnlink() else askUnlink = true },
                    label = { Text(if (askUnlink) "Tap again to unlink" else "Unlink this watch") },
                    icon = { Emoji("🔗") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)) {
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(30.dp))
        Text("amend", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Amend.Text)
    }
}

@Composable
private fun NextTreeCard(s: WatchState, onClick: () -> Unit) {
    val left = (s.perTree - s.growing).coerceAtLeast(0)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Amend.Surface)
            .clickable(onClick = onClick)
            .padding(top = 6.dp, bottom = 10.dp),
    ) {
        GrowingTree(s.growing.toFloat() / s.perTree, s.growSeed, s.trees, Modifier.fillMaxWidth().height(78.dp))
        Text("${s.growing} / ${s.perTree}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Amend.Text)
        Text("$left points to your next tree", fontSize = 11.sp, color = Amend.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StepsChip(s: WatchState, onClick: () -> Unit) {
    val p = s.stepsToday.toFloat() / s.stepsGoal
    Chip(
        onClick = onClick,
        label = { Text("${fmt(s.stepsToday)} steps") },
        secondaryLabel = { Text("${(p * 100).toInt().coerceAtMost(999)}% of ${fmt(s.stepsGoal)}") },
        icon = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(ChipDefaults.IconSize + 6.dp)) {
                CircularProgressIndicator(
                    progress = p.coerceIn(0f, 1f), indicatorColor = Amend.Green, trackColor = Amend.Track,
                    strokeWidth = 3.dp, modifier = Modifier.fillMaxSize(),
                )
                Text("👣", fontSize = 10.sp)
            }
        },
        colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ForestChip(s: WatchState, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        label = { Text("Your forest") },
        secondaryLabel = {
            val trees = if (s.trees == 1) "1 tree" else "${fmt(s.trees)} trees"
            Text(if (s.streak > 0) "$trees · 🔥 ${s.streak} days" else trees)
        },
        icon = { Emoji("🌳") },
        colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun Emoji(e: String) {
    Box(Modifier.size(ChipDefaults.IconSize + 6.dp).clip(CircleShape).background(Amend.SurfaceHigh), contentAlignment = Alignment.Center) {
        Text(e, fontSize = 13.sp)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text, textAlign = TextAlign.Center, color = Amend.Muted, fontSize = 13.sp,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
internal fun ForestScreen(state: WatchState?) {
    val list = rememberScalingLazyListState()
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(list) },
        modifier = Modifier.background(Amend.Bg),
    ) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxSize().background(Amend.Bg)) {
            item { ListHeader { Text("Your forest", fontWeight = FontWeight.Bold, color = Amend.Green) } }
            val s = state
            if (s == null) {
                item { Hint("Open amend on your phone to see your forest.") }
                return@ScalingLazyColumn
            }
            item {
                ForestScene(
                    s.trees, s.seeds, s.growSeed, s.growing.toFloat() / s.perTree,
                    Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(22.dp)).background(Amend.Surface),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Stat("🌳", fmt(s.trees), "trees")
                    Stat("🌱", fmt(s.points), "points")
                    Stat("🔥", fmt(s.streak), "days")
                }
            }
            item { NextTreeBar(s) }
            item { Hint("Chat, walk and take eco challenges on your phone to grow more trees.") }
        }
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(52.dp).clip(RoundedCornerShape(16.dp)).background(Amend.Surface).padding(vertical = 6.dp),
    ) {
        Text(emoji, fontSize = 13.sp)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Amend.Text, maxLines = 1)
        Text(label, fontSize = 10.sp, color = Amend.Muted)
    }
}

@Composable
private fun NextTreeBar(s: WatchState) {
    val p = (s.growing.toFloat() / s.perTree).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
        Text("Next tree · ${s.growing}/${s.perTree}", fontSize = 12.sp, color = Amend.Muted)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Amend.Track)) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(Amend.Green))
        }
    }
}

@Composable
internal fun StepsScreen(state: WatchState?) {
    Scaffold(timeText = { TimeText() }, modifier = Modifier.background(Amend.Bg)) {
        Box(Modifier.fillMaxSize().background(Amend.Bg), contentAlignment = Alignment.Center) {
            val s = state
            if (s == null || !s.stepsEnabled) {
                Hint(if (s == null) "Open amend on your phone to connect this watch." else "Turn on step counting in amend on your phone.")
                return@Box
            }
            val p = s.stepsToday.toFloat() / s.stepsGoal
            CircularProgressIndicator(
                progress = p.coerceIn(0f, 1f),
                startAngle = 295f, endAngle = 245f,
                indicatorColor = Amend.Green, trackColor = Amend.Track, strokeWidth = 10.dp,
                modifier = Modifier.fillMaxSize().padding(6.dp),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("👣", fontSize = 18.sp)
                Text(fmt(s.stepsToday), fontWeight = FontWeight.Bold, fontSize = 34.sp, color = Amend.Text)
                Text("of ${fmt(s.stepsGoal)} steps", fontSize = 12.sp, color = Amend.Muted)
                Spacer(Modifier.height(6.dp))
                Text(
                    String.format(Locale.US, "%.1f km · %d%%", s.km, (p * 100).toInt()),
                    fontSize = 13.sp, color = Amend.Mint,
                )
            }
        }
    }
}

@Composable
internal fun ChatChip(c: WatchChat, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        label = {
            Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.Normal)
        },
        secondaryLabel = { Text((if (c.lastFromMe) "You: " else "") + c.last, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = { Avatar(c.name, c.unread) },
        colors = ChipDefaults.secondaryChipColors(backgroundColor = Amend.Surface),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Avatar(name: String, unread: Int) {
    Box(Modifier.size(ChipDefaults.LargeIconSize), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(Amend.Leaf), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase().ifBlank { "•" }, fontWeight = FontWeight.Bold, color = Color.White)
        }
        if (unread > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).size(14.dp).clip(CircleShape).background(Amend.Mint),
                contentAlignment = Alignment.Center,
            ) { Text(if (unread > 9) "9+" else "$unread", fontSize = 8.sp, color = Amend.Bg, fontWeight = FontWeight.Bold) }
        }
    }
}
