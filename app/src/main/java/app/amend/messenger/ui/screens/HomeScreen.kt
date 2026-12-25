package app.amend.messenger.ui.screens

import app.amend.messenger.ui.components.rememberLocationAsk
import app.amend.messenger.ui.theme.Brand
import app.amend.messenger.ui.theme.LocalDark

import app.amend.messenger.util.StepTracker
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import kotlinx.coroutines.launch
import app.amend.messenger.net.Nip05
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import app.amend.messenger.ui.Text
import app.amend.messenger.ui.tr
import app.amend.messenger.util.WearSync
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.amend.messenger.AmendApp
import app.amend.messenger.MainActivity
import app.amend.messenger.core.crypto.Nip19
import app.amend.messenger.data.AmendEvent
import app.amend.messenger.data.AmendRepository
import app.amend.messenger.data.Conversation
import app.amend.messenger.data.EcoRules
import app.amend.messenger.data.MessageStatus
import app.amend.messenger.data.MessageType
import app.amend.messenger.data.Profile
import app.amend.messenger.ui.LocalParticles
import app.amend.messenger.ui.components.LeafAvatar
import app.amend.messenger.ui.components.LivingSky
import app.amend.messenger.ui.components.ParticleKind
import app.amend.messenger.ui.components.bouncy
import app.amend.messenger.ui.components.drawPrecip
import app.amend.messenger.ui.components.drawTree
import app.amend.messenger.ui.components.isNight
import app.amend.messenger.ui.components.rememberHaptics
import app.amend.messenger.ui.components.rememberHourOfDay
import app.amend.messenger.ui.components.rememberSway
import app.amend.messenger.ui.theme.LocalEfficiency
import app.amend.messenger.util.SosManager
import app.amend.messenger.util.SosPrefs
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Tab(val label: String, val icon: ImageVector) {
    CHATS("Chats", Icons.Rounded.Forum),
    // forest, eco map and animal welfare live together here
    FOREST("Welfare", Icons.Rounded.Pets),
    IMPACT("Impact", Icons.Rounded.Eco),
    YOU("You", Icons.Rounded.Person),
}

@Composable
fun HomeScreen(app: AmendApp, repo: AmendRepository, openChat: (String) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.CHATS) }
    StepPermissionOnce()
    var showNewChat by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var toast by remember { mutableStateOf<String?>(null) }
    // screen-level, so work started from a dialog isn't cancelled when the dialog closes
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) { (context as? MainActivity)?.requestNotificationPermission() }

    // One-time: allow location now, so an SOS can share it instantly in an emergency.
    val sosPrefs = remember { SosPrefs(context) }
    var askLocation by remember { mutableStateOf(false) }
    val locationLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { }
    LaunchedEffect(Unit) {
        delay(1_500) // let the notification permission dialog go first
        if (sosPrefs.enabled && !sosPrefs.askedLocation && !SosManager.hasLocationPermission(context)) {
            askLocation = true
        }
    }
    // the full location disclosure (Google Play's Prominent Disclosure) before Android's prompt
    val locationAsk = rememberLocationAsk()
    LaunchedEffect(askLocation) {
        if (askLocation) {
            askLocation = false
            sosPrefs.askedLocation = true
            locationAsk.ask {
                locationLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }
    LaunchedEffect(repo) {
        repo.events.collect { e ->
            when (e) {
                is AmendEvent.TreeGrown -> { toast = "🌳 A ${e.tree.species.name} joined your forest!"; haptics.success() }
                is AmendEvent.PointsEarned -> toast = "🌱 +${e.points} · ${e.reason}"
                else -> Unit
            }
        }
    }
    LaunchedEffect(toast) { if (toast != null) { delay(2600); toast = null } }

    val backdrop = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var contentPos by remember { mutableStateOf(Offset.Zero) }
    var barPos by remember { mutableStateOf(Offset.Zero) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // a floating bar of frosted glass: one rounded pill, four separate round buttons; the
            // chosen one grows to show its name. What scrolls behind it shows through, blurred.
            val pill = RoundedCornerShape(50)
            val dark = LocalDark.current
            val blur = android.os.Build.VERSION.SDK_INT >= 31
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .shadow(10.dp, pill, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
                        .onGloballyPositioned { barPos = it.positionInRoot() },
                ) {
                    // the frosted backdrop: the screen behind, blurred (Android 12+)
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer {
                                clip = true; shape = pill
                                if (blur) renderEffect = androidx.compose.ui.graphics.BlurEffect(26.dp.toPx(), 26.dp.toPx(), androidx.compose.ui.graphics.TileMode.Clamp)
                            }
                            .drawBehind {
                                drawRect(if (dark) Color.Black else Color.White)
                                translate(contentPos.x - barPos.x, contentPos.y - barPos.y) { drawLayer(backdrop) }
                            },
                    )
                    // the glass itself: a light tint, a shine along the top, a bright thin rim
                    Box(
                        Modifier.matchParentSize()
                            .clip(pill)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = if (blur) (if (dark) 0.42f else 0.48f) else 0.86f))
                            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.35f), Color.Transparent)))
                            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.28f else 0.8f), Color.White.copy(alpha = if (dark) 0.06f else 0.25f))), pill),
                    )
                    Row(
                        Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Tab.entries.forEach { t ->
                            val selected = t == tab
                            val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "tabScale")
                            Row(
                                Modifier
                                    .height(52.dp)
                                    .clip(pill)
                                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .clickable { if (!selected) { haptics.tick(); tab = t } }
                                    .animateContentSize(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))
                                    .padding(horizontal = if (selected) 18.dp else 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    t.icon, contentDescription = t.label,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp).scale(scale),
                                )
                                if (selected) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(t.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(tab == Tab.CHATS, enter = scaleIn(spring(Spring.DampingRatioMediumBouncy)), exit = fadeOut()) {
                val source = remember { MutableInteractionSource() }
                FloatingActionButton(
                    onClick = { haptics.tap(); showNewChat = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(22.dp),
                    interactionSource = source,
                    modifier = Modifier.bouncy(source),
                ) { Icon(Icons.Filled.Add, contentDescription = "New chat") }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { contentPos = it.positionInRoot() }
                .drawWithContent {
                    backdrop.record { this@drawWithContent.drawContent() }
                    drawLayer(backdrop)
                },
        ) {
            // each tab keeps its scroll position when you switch away and back
            val tabStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220)) + slideInVertically(androidx.compose.animation.core.spring(stiffness = 600f)) { it / 24 } togetherWith fadeOut(tween(120)) },
                label = "tabs",
            ) { t ->
                tabStates.SaveableStateProvider(t.name) {
                    when (t) {
                        Tab.CHATS -> ChatsTab(repo, openChat, onScan = { haptics.tap(); showScanner = true })
                        Tab.FOREST -> ForestTab(repo, openChat)
                        Tab.IMPACT -> ImpactTab(repo, openReports = { openChat(StepTracker.REPORTS_PEER) })
                        Tab.YOU -> YouTab(app, repo, openSettings = { openChat(SETTINGS_ROUTE) }, openChat = openChat)
                    }
                }
            }
            // in-app toast for points and new trees
            AnimatedVisibility(
                visible = toast != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(Brand.moss, Brand.leaf)))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) { Text(toast ?: "", color = Color.White, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }

    AnimatedVisibility(
        visible = showScanner,
        enter = fadeIn(tween(250)) + scaleIn(initialScale = 1.06f),
        exit = fadeOut(tween(200)),
    ) {
        QrScannerScreen(
            myKey = repo.me,
            onFound = { pub ->
                showScanner = false
                repo.addContact(pub)
                openChat(pub)
            },
            onClose = { showScanner = false },
            onWatch = { code ->
                showScanner = false
                toast = "Linking your watch…"
                scope.launch {
                    val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { WearSync.link(context, code) }
                    if (name != null) haptics.success() else haptics.reject()
                    toast = if (name != null) tr("Watch linked") + " ✓ " + name else tr("Couldn't reach the watch. Keep it near your phone and try again.")
                }
            },
        )
    }

    if (showNewChat) {
        NewChatDialog(
            repo = repo,
            onDismiss = { showNewChat = false },
            onStart = { pubOrName, nick ->
                if (pubOrName.contains("@")) {
                    // a name like faisal@getamend.app: look up its key first
                    scope.launch {
                        val pub = Nip05.resolve(pubOrName)
                        if (pub == null) {
                            haptics.reject()
                            toast = "Couldn't find $pubOrName"
                        } else {
                            repo.addContact(pub, nick)
                            showNewChat = false
                            haptics.success()
                            openChat(pub)
                        }
                    }
                } else {
                    repo.addContact(pubOrName, nick)
                    showNewChat = false
                    haptics.success()
                    openChat(pubOrName)
                }
            },
            onGarden = { name, members ->
                showNewChat = false
                haptics.success()
                scope.launch { runCatching { repo.createGroup(name, members) }.onSuccess { openChat(it) } }
            },
        )
    }
}

@Composable
private fun NewChatDialog(
    repo: AmendRepository,
    onDismiss: () -> Unit,
    onStart: (String, String) -> Unit,
    onGarden: (String, List<String>) -> Unit,
) {
    var garden by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var nick by remember { mutableStateOf("") }
    var gardenName by remember { mutableStateOf("") }
    val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val parsed = Nip19.parsePublicKey(key)
    val haptics = rememberHaptics()
    val conversations by repo.conversations.collectAsStateWithLifecycle()
    val contacts = remember(conversations) {
        conversations.values.filter { !it.isGroup && it.peer != repo.me && repo.isAccepted(it.peer) }
            .sortedByDescending { it.lastActivity }.map { it.peer }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (garden) "Plant a shared garden" else "Start a conversation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModePill("💬 Chat", !garden) { garden = false; haptics.tick() }
                    ModePill("🌳 Shared garden", garden) { garden = true; haptics.tick() }
                }
                if (!garden) {
                    Text("Paste your friend's amend ID (npub1…) or their name@domain address. Any Nostr app that supports private messages (NIP-17) works too.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = key, onValueChange = { key = it.trim() },
                        label = { Text("npub1… or name@getamend.app") }, singleLine = true,
                        isError = key.isNotEmpty() && parsed == null && !key.contains("@"),
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = nick, onValueChange = { nick = it.take(40) },
                        label = { Text("Nickname (optional)") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        "A group chat where everyone grows one plant together. End-to-end encrypted: each message is sealed separately for every member.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = gardenName, onValueChange = { gardenName = it.take(60) },
                        label = { Text("Garden name (e.g. Family 🌻)") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Who's in it · ${picked.size} picked", style = MaterialTheme.typography.titleSmall)
                    if (contacts.isEmpty()) {
                        Text("Chat with people one-to-one first — then you can plant a garden with them.", style = MaterialTheme.typography.bodySmall)
                    }
                    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        contacts.forEach { pub ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .clickable { if (pub in picked) picked.remove(pub) else picked.add(pub); haptics.tick() }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Checkbox(checked = pub in picked, onCheckedChange = { on -> if (on) picked.add(pub) else picked.remove(pub) })
                                Text(repo.displayName(pub), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!garden) {
                TextButton(onClick = {
                    when {
                        parsed != null -> onStart(parsed, nick)
                        key.contains("@") -> onStart(key, nick) // a NIP-05 name: resolved by the caller
                        else -> haptics.reject()
                    }
                }, enabled = key.isNotEmpty()) { Text("Start") }
            } else {
                TextButton(onClick = { onGarden(gardenName, picked.toList()) }, enabled = picked.size >= 2) { Text("Plant") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------- Chats tab

@Composable
private fun ChatsTab(repo: AmendRepository, openChat: (String) -> Unit, onScan: () -> Unit) {
    val conversations by repo.conversations.collectAsStateWithLifecycle()
    val profiles by repo.profiles.collectAsStateWithLifecycle()
    val eco by repo.eco.collectAsStateWithLifecycle()
    val incomingSos by repo.incomingSos.collectAsStateWithLifecycle()
    val sorted = remember(conversations) {
        conversations.values.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.lastActivity })
    }
    val (accepted, allRequests) = sorted.partition { repo.isAccepted(it.peer) || it.messages.any { m -> m.fromMe } }
    // requests that sent a photo, video or file wait in their own folder (StrangerShield)
    val (filtered, requests) = allRequests.partition { app.amend.messenger.util.StrangerShield.isFiltered(it, false) }
    var showFiltered by remember { mutableStateOf(false) }
    var blockAllFiltered by remember { mutableStateOf(false) }
    var showInstant by remember { mutableStateOf(false) }
    if (showInstant) InstantCameraScreen(repo, presetRecipients = emptyList(), onClose = { showInstant = false })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = floatingBarSpace() + 72.dp)) {
        item { ChatsHeader(repo, profiles[repo.me], eco.forest.currentProgress, eco.trees.size, onScan, onGrove = { openChat(GROVE_ROUTE) }, onSos = { openChat(SOS_ROUTE) }, onInstant = { showInstant = true }) }
        item { EcosiaSearchBar() }
        item { StoriesTray(repo) }
        // Friends who need help right now — always on top
        val activeSos = incomingSos.values.filter { it.active }.sortedByDescending { it.updatedAt }
        items(activeSos, key = { "sos" + it.peer }) { sos ->
            IncomingSosCard(sos, repo.displayName(sos.peer), onOpenChat = { openChat(sos.peer) }, onDismiss = { repo.dismissIncomingSos(sos.peer) })
        }
        if (requests.isNotEmpty()) {
            item { SectionLabel("🌾 Message requests · ${requests.size}") }
            items(requests, key = { "r" + it.peer }) { c -> ConversationRow(repo, c, profiles[c.peer], openChat, isRequest = true) }
        }
        if (filtered.isNotEmpty()) {
            item(key = "filtered") {
                Row(
                    Modifier.fillMaxWidth().clickable { showFiltered = !showFiltered }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("🚫 Filtered requests · ${filtered.size}", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "People you haven't accepted who sent photos, videos or files. Nothing is shown until you open one.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(if (showFiltered) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (showFiltered) {
                items(filtered, key = { "f" + it.peer }) { c -> ConversationRow(repo, c, profiles[c.peer], openChat, isRequest = true) }
                item(key = "filtered-block") {
                    TextButton(onClick = { blockAllFiltered = true }, modifier = Modifier.padding(start = 12.dp)) {
                        Text("Block all ${filtered.size}", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (requests.isNotEmpty() || filtered.isNotEmpty()) {
            item { SectionLabel("💬 Conversations") }
        }
        if (accepted.isEmpty() && requests.isEmpty() && filtered.isEmpty()) {
            item { EmptyChats() }
        }
        item(key = "walking") { WalkingChatRow(onOpen = { openChat(StepTracker.REPORTS_PEER) }) }
        items(accepted, key = { it.peer }) { c -> ConversationRow(repo, c, profiles[c.peer], openChat, isRequest = false) }
    }
    if (blockAllFiltered) {
        AlertDialog(
            onDismissRequest = { blockAllFiltered = false },
            title = { Text("Block all filtered requests?") },
            text = { Text("They can't message you again, and their messages are deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = { blockAllFiltered = false; filtered.forEach { repo.block(it.peer) } }) { Text("Block all", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { blockAllFiltered = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun ChatsHeader(repo: AmendRepository, me: Profile?, progress: Float, trees: Int, onScan: () -> Unit, onGrove: () -> Unit = {}, onSos: () -> Unit = {}, onInstant: () -> Unit = {}) {
    val growing = remember(trees) { repo.growingSpecies() }
    val hour = rememberHourOfDay()
    val sway by rememberSway()
    val efficiency = LocalEfficiency.current
    val mood = app.amend.messenger.util.rememberSceneFx()
    val precipPhase by androidx.compose.animation.core.rememberInfiniteTransition(label = "precip")
        .animateFloat(
            0f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(if (efficiency) 3200 else 1500, easing = androidx.compose.animation.core.LinearEasing),
                androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "precipPhase",
        )
    val greeting = when (hour.toInt()) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        in 18..21 -> "Good evening"
        else -> "Good night"
    }
    val haptics = rememberHaptics()
    val particles = LocalParticles.current
    var treeCenter by remember { mutableStateOf(Offset.Zero) }
    var headerTop by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .onGloballyPositioned { headerTop = it.positionInRoot() }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptics.tick()
                particles.burst(headerTop + treeCenter, ParticleKind.LEAVES, 18, 0.7f)
            }
    ) {
        LivingSky(Modifier.fillMaxSize(), hour = hour, animate = !efficiency)
        Canvas(Modifier.fillMaxSize()) {
            val ground = size.height * 0.86f
            val hill = Path().apply {
                moveTo(0f, ground)
                quadraticTo(size.width * 0.75f, ground - 60f, size.width, ground - 10f)
                lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            val night = isNight(hour)
            drawPath(hill, app.amend.messenger.ui.theme.AppThemes.current.look.let { if (night) it.hillNight else it.hillDay })
            if (mood.snow > 0.02f) {
                drawRect(
                    Color.White.copy(alpha = 0.5f * mood.snow),
                    topLeft = Offset(0f, ground - 12f),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height - ground + 12f),
                )
            }
            treeCenter = Offset(size.width * 0.78f, ground - 40f)
            drawTree(growing, progress.coerceAtLeast(0.12f), 7 + trees, Offset(size.width * 0.78f, ground - 34f), size.height * 0.95f, sway, night = night, autumn = mood.autumn, snow = mood.snow)
            if (mood.hasPrecip) drawPrecip(mood.rain, mood.snow, precipPhase, efficiency)
        }
        // SOS (opens the SOS map) and QR scanner, top-right
        Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SosButton(onOpen = onSos)
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { haptics.tap(); onInstant() },
                modifier = Modifier.clip(CircleShape).background(Color(0x33FFFFFF)),
            ) {
                Text("📸", fontSize = 20.sp, modifier = Modifier.semantics { contentDescription = "Send an Instant" })
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { haptics.tap(); onGrove() },
                modifier = Modifier.clip(CircleShape).background(Color(0x33FFFFFF)),
            ) {
                Text("🌿", fontSize = 20.sp, modifier = Modifier.semantics { contentDescription = "The Grove: public notes" })
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = onScan,
                modifier = Modifier.clip(CircleShape).background(Color(0x33FFFFFF)),
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan a QR code", tint = Color.White)
            }
        }
        Column(Modifier.statusBarsPadding().padding(start = 20.dp, top = 64.dp, bottom = 20.dp, end = 20.dp)) {
            Text("$greeting${me?.name?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""}", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                if (trees == 0) "Your first tree is ${(progress * 100).toInt()}% grown" else "$trees ${if (trees == 1) "tree" else "trees"} in your forest · next one ${(progress * 100).toInt()}%",
                color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun EmptyChats() {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🌱", fontSize = 56.sp)
        Spacer(Modifier.height(8.dp))
        Text("No conversations yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Tap + and paste a friend's amend ID. Share yours from the You tab.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(repo: AmendRepository, c: Conversation, profile: Profile?, openChat: (String) -> Unit, isRequest: Boolean) {
    val haptics = rememberHaptics()
    var confirmDelete by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { haptics.success(); repo.setPinned(c.peer, !c.pinned); false }
            SwipeToDismissBoxValue.EndToStart -> { haptics.heavy(); confirmDelete = true; false }
            SwipeToDismissBoxValue.Settled -> false
        }
    })
    val name = repo.displayName(c.peer)
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (toRight) Brand.leaf else Color(0xFFE5534B))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(if (toRight) Icons.Filled.PushPin else Icons.Filled.Delete, contentDescription = null, tint = Color.White)
            }
        },
    ) {
        val garden = EcoRules.gardenFor(repo.me, c)
        val last = c.lastMessage
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(onClick = { haptics.tap(); repo.markRead(c.peer); openChat(c.peer) }, onLongClick = { haptics.heavy(); repo.setPinned(c.peer, !c.pinned) })
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LeafAvatar(c.peer, profile, 54.dp, garden)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (c.pinned) Text("📌 ", fontSize = 12.sp)
                    if (c.isGroup) Text("🌳 ", fontSize = 12.sp)
                    if (c.disappearSecs > 0) Text("⏳ ", fontSize = 12.sp)
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                Spacer(Modifier.height(2.dp))
                // a friend's words are shown as they are; only amend's own labels are translated
                Text(
                    androidx.compose.ui.text.AnnotatedString(when {
                        isRequest && c.isGroup -> tr("Invited you to a shared garden · tap to review")
                        isRequest -> tr("Wants to chat · tap to review")
                        last == null -> tr("${garden.species.emoji} Say hello to grow your garden")
                        last.type == MessageType.UNSENT -> tr("🚫 Message unsent")
                        last.status == MessageStatus.SCHEDULED -> tr("🕒 Scheduled: ") + last.text
                        last.type == MessageType.NOTICE -> last.text
                        last.type == MessageType.ECO_CARD -> tr("🌱 Eco challenge")
                        last.type == MessageType.SOS -> tr(if (last.cardId == "stop") "✅ SOS ended" else "🆘 SOS")
                        c.isGroup && !last.fromMe && last.author != null -> repo.displayName(last.author) + ": " + last.text
                        else -> (if (last.fromMe) tr("You: ") else "") + last.text
                    }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                last?.let { Text(formatTime(it.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.height(4.dp))
                AnimatedVisibility(c.unread > 0, enter = scaleIn(spring(Spring.DampingRatioHighBouncy)), exit = fadeOut()) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(c.unread.coerceAtMost(99).toString(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete conversation?") },
            text = { Text("Messages with $name are removed from this phone. Their shared garden will regrow if you chat again.") },
            confirmButton = { TextButton(onClick = { repo.deleteConversation(c.peer); confirmDelete = false }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

// built once: a formatter is costly to make, and the chat list formats a time per row
private val TIME_TODAY: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_THIS_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")
private val TIME_OLDER: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

fun formatTime(epochSeconds: Long): String {
    val dt = Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return when {
        dt.toLocalDate() == today -> dt.format(TIME_TODAY)
        dt.toLocalDate() == today.minusDays(1) -> "Yesterday"
        dt.year == today.year -> dt.format(TIME_THIS_YEAR)
        else -> dt.format(TIME_OLDER)
    }
}

/** Room to leave at the end of a tab's scrolling content, so nothing stays hidden behind the floating bar. */
@Composable
internal fun floatingBarSpace(): androidx.compose.ui.unit.Dp =
    androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp
