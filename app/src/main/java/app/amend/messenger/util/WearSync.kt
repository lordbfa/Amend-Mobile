package app.amend.messenger.util

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.amend.messenger.AmendApp
import app.amend.messenger.core.RateWindow
import app.amend.messenger.data.AmendRepository
import app.amend.messenger.data.ChatMessage
import app.amend.messenger.data.MessageType
import app.amend.messenger.eco.EcoPoints
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the amend watch app up to date. The private key and all networking stay on
 * the phone: the phone sends the watch a small summary (recent chats, forest, steps)
 * over the Wear OS data layer, and the watch sends replies back for the phone to
 * encrypt and send. Nothing is sent unless a watch with amend installed is nearby.
 */
object WearSync {
    /** Older versions wrote one unsealed copy here; it's deleted when a watch is linked. */
    private const val LEGACY_STATE_PATH = "/amend/state"
    /** Each linked watch gets its own sealed copy at /amend/state/<watch node id>. */
    const val STATE_PREFIX = "/amend/state/"
    const val PAIRED_PATH = "/amend/paired"
    const val UNPAIRED_PATH = "/amend/unpaired"
    const val UNLINK_PATH = "/amend/unlink"
    const val SEND_PATH = "/amend/send"
    const val READ_PATH = "/amend/read"
    const val REFRESH_PATH = "/amend/refresh"
    private const val WATCH_CAPABILITY = "amend_watch"
    private const val TAG = "WearSync"

    private const val MAX_CHATS = 15
    private const val MAX_TREES = 8
    private const val THREADS = 8
    private const val MESSAGES_PER_THREAD = 25

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @OptIn(FlowPreview::class)
    fun attach(context: Context, repo: AmendRepository) {
        val app = context.applicationContext
        job?.cancel()
        // older versions kept one unsealed copy for any amend watch: remove it
        scope.launch { runCatching { Tasks.await(Wearable.getDataClient(app).deleteDataItems(android.net.Uri.parse("wear://*$LEGACY_STATE_PATH"))) } }
        job = scope.launch {
            combine(repo.conversations, repo.profiles, repo.eco, StepTracker.ui) { _, _, _, _ -> Unit }
                .debounce(1500)
                .collect { runCatching { push(app, repo) }.onFailure { Log.w(TAG, "push failed", it) } }
        }
    }

    /** Send the summary now (when the watch asks for it). */
    fun refresh(context: Context) {
        val repo = (context.applicationContext as? AmendApp)?.repository?.value ?: return
        scope.launch { runCatching { push(context.applicationContext, repo, force = true) } }
    }

    private fun reachableWatches(context: Context): Set<String> = runCatching {
        Tasks.await(Wearable.getCapabilityClient(context).getCapability(WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE))
            .nodes.map { it.id }.toSet()
    }.getOrDefault(emptySet())

    /** Sends each linked watch that's nearby its own copy, sealed with that watch's key. */
    private fun push(context: Context, repo: AmendRepository, force: Boolean = false) {
        val links = WatchLinks.all(context)
        if (links.isEmpty()) return
        val near = reachableWatches(context)
        val targets = if (force) links else links.filter { it.node in near }
        if (targets.isEmpty()) return
        val json = summary(repo)
        val data = Wearable.getDataClient(context)
        targets.forEach { w ->
            val path = STATE_PREFIX + w.node
            val req = PutDataMapRequest.create(path).apply {
                dataMap.putString("box", WatchLinks.seal(w.key, path, json))
                dataMap.putLong("at", System.currentTimeMillis()) // makes every push a change
            }.asPutDataRequest().setUrgent()
            runCatching { Tasks.await(data.putDataItem(req)) }
        }
    }

    /**
     * A code scanned from a watch: tell that watch we saw its key, then start sending it updates.
     * Returns the watch's name, or null if it couldn't be reached.
     */
    fun link(context: Context, qr: String): String? {
        val (node, key) = WatchLinks.parse(qr) ?: return null
        val app = context.applicationContext
        val proof = WatchLinks.mac(key, "amend-watch-paired:$node")
        val sent = runCatching {
            Tasks.await(
                Wearable.getMessageClient(app).sendMessage(node, PAIRED_PATH, JSONObject().put("proof", proof).toString().toByteArray()),
                10, java.util.concurrent.TimeUnit.SECONDS,
            )
        }.isSuccess
        if (!sent) return null
        val name = runCatching {
            Tasks.await(Wearable.getNodeClient(app).connectedNodes, 5, java.util.concurrent.TimeUnit.SECONDS)
                .firstOrNull { it.id == node }?.displayName
        }.getOrNull() ?: "Watch"
        WatchLinks.add(app, WatchLinks.Link(node, key, name, System.currentTimeMillis()))
        // updates from before the link (older versions sent them unsealed) are removed
        runCatching { Tasks.await(Wearable.getDataClient(app).deleteDataItems(android.net.Uri.parse("wear://*$LEGACY_STATE_PATH"))) }
        (app as? AmendApp)?.repository?.value?.let { repo -> scope.launch { runCatching { push(app, repo, force = true) } } }
        return name
    }

    /** Unlink a watch: it forgets its key (if it's near), and its copy of your chats is deleted. */
    fun unlink(context: Context, node: String) {
        val app = context.applicationContext
        val w = WatchLinks.all(app).firstOrNull { it.node == node }
        WatchLinks.remove(app, node)
        scope.launch {
            if (w != null) runCatching {
                val proof = WatchLinks.mac(w.key, "amend-watch-unpaired:$node")
                Tasks.await(Wearable.getMessageClient(app).sendMessage(node, UNPAIRED_PATH, JSONObject().put("proof", proof).toString().toByteArray()))
            }
            runCatching { Tasks.await(Wearable.getDataClient(app).deleteDataItems(android.net.Uri.parse("wear://*$STATE_PREFIX$node"))) }
        }
    }

    /** Sign-out / starting over: every watch link and copy goes. */
    fun forgetAll(context: Context) {
        WatchLinks.all(context).forEach { unlink(context, it.node) }
        WatchLinks.clear(context)
    }

    private const val PREFS = "amend_privacy"
    private const val KEY_PREVIEWS = "watch_previews"

    /** Whether the words of your messages are sent to the watch, or only that there is one. */
    var showText by mutableStateOf(true)
        private set

    fun load(context: Context) {
        showText = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PREVIEWS, true)
    }

    fun setShowText(context: Context, on: Boolean) {
        showText = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PREVIEWS, on).apply()
        refresh(context) // the watch drops (or gets back) the words right away
    }

    /** Replies the watch may send per minute: plenty for a person, not for a runaway loop. */
    private val sends = RateWindow(MAX_SENDS_PER_MINUTE, 60_000)

    private const val MAX_SENDS_PER_MINUTE = 20
    private const val MAX_REQUEST_BYTES = 16 * 1024
    private const val MAX_REPLY_CHARS = 2000

    private fun preview(m: ChatMessage): String = if (!showText && (m.type == MessageType.TEXT || m.type == MessageType.NOTICE)) "💬 Message" else when (m.type) {
        MessageType.VOICE -> "🎤 Voice message"
        MessageType.VIDEO -> "🎬 Video message"
        MessageType.FILE -> "📷 Photo"
        MessageType.ECO_CARD -> "🌱 Eco challenge"
        MessageType.SOS -> if (m.cardId == "stop") "✅ SOS ended" else "🆘 SOS"
        MessageType.CALL -> "📞 Call"
        MessageType.ECO_PROOF -> "🌳 A tree they planted"
        MessageType.UNSENT -> "🚫 Message unsent"
        MessageType.NOTICE -> m.text
        MessageType.LIVE -> "📍 Live location"
        MessageType.TEXT -> m.text
    }.take(300)

    private fun summary(repo: AmendRepository): String {
        val chats = repo.conversations.value.values
            .filter { it.messages.isNotEmpty() && repo.isAccepted(it.peer) }
            .sortedByDescending { it.lastActivity }
            .take(MAX_CHATS)
        val eco = repo.eco.value
        val steps = StepTracker.ui.value
        val trees = eco.trees.size
        val inCurrent = (eco.totalPoints - trees * EcoPoints.PER_TREE).coerceIn(0, EcoPoints.PER_TREE)
        val root = JSONObject()
            .put("v", 1)
            .put("forest", JSONObject().put("trees", trees).put("points", eco.totalPoints)
                .put("growing", inCurrent).put("perTree", EcoPoints.PER_TREE).put("streak", eco.streak)
                // only the first 3 bytes of each seed: enough to draw the same species and shape
                .put("seeds", JSONArray(eco.trees.takeLast(MAX_TREES).map { it.seedHex.take(6) }))
                .put("growSeed", repo.growingSeedHex().take(6)))
            .put("steps", JSONObject().put("today", steps.today).put("goal", steps.goal)
                .put("km", steps.todayKm).put("enabled", steps.enabled && steps.hasSensor))
        val arr = JSONArray()
        chats.forEachIndexed { i, c ->
            val last = c.lastMessage!!
            val o = JSONObject()
                .put("peer", c.peer).put("name", repo.displayName(c.peer)).put("unread", c.unread)
                .put("last", preview(last)).put("lastFromMe", last.fromMe).put("time", last.createdAt)
            if (i < THREADS) {
                val msgs = JSONArray()
                c.messages.takeLast(MESSAGES_PER_THREAD).forEach { m ->
                    msgs.put(JSONObject().put("id", m.id).put("me", m.fromMe).put("t", preview(m)).put("at", m.createdAt)
                        .put("s", m.status.name))
                }
                o.put("messages", msgs)
            }
            arr.put(o)
        }
        root.put("chats", arr)
        return root.toString()
    }

    /**
     * A reply or "read" from the watch. Only a watch you linked by scanning its code is listened
     * to, and every request must be signed with that watch's key. Runs on the listener's thread.
     */
    fun handle(context: Context, event: MessageEvent) {
        val app = context.applicationContext as? AmendApp ?: return
        val data = event.data ?: ByteArray(0)
        if (data.size > MAX_REQUEST_BYTES) return
        val link = WatchLinks.all(app).firstOrNull { it.node == event.sourceNodeId }
        if (link == null) {
            Log.w(TAG, "ignored a request from a watch that isn't linked")
            return
        }
        val outer = runCatching { JSONObject(String(data, Charsets.UTF_8)) }.getOrNull() ?: return
        val p = outer.optString("p")
        if (!WatchLinks.sameMac(outer.optString("mac"), WatchLinks.mac(link.key, event.path + "\n" + p))) {
            Log.w(TAG, "ignored a request with a wrong signature")
            return
        }
        if (event.path == UNLINK_PATH) {
            WatchLinks.remove(app, link.node)
            runCatching { Tasks.await(Wearable.getDataClient(app).deleteDataItems(android.net.Uri.parse("wear://*$STATE_PREFIX${link.node}"))) }
            return
        }
        val repo = app.repository.value ?: return
        val body = runCatching { JSONObject(p) }.getOrNull()
        when (event.path) {
            SEND_PATH -> {
                val peer = body?.optString("peer").orEmpty()
                val text = body?.optString("text").orEmpty().trim().take(MAX_REPLY_CHARS)
                if (peer.isBlank() || text.isBlank() || repo.conversations.value[peer] == null) return
                // the watch only ever shows accepted chats, so it can only reply in those
                if (!repo.isAccepted(peer) || repo.isBlocked(peer) || !sends.allow()) return
                runBlocking { withTimeoutOrNull(25_000) { runCatching { repo.sendText(peer, text) } } }
                repo.markRead(peer)
            }
            READ_PATH -> body?.optString("peer")?.takeIf { it.isNotBlank() && repo.conversations.value[it] != null }?.let { repo.markRead(it) }
            REFRESH_PATH -> runCatching { push(app, repo, force = true) }
        }
    }
}

/**
 * Watches linked by scanning their code. Each has its own 32-byte key (from the code); the list
 * is kept sealed with the phone's Keystore (see [SealedPrefs]).
 */
object WatchLinks {
    data class Link(val node: String, val key: ByteArray, val name: String, val at: Long)

    private const val PREFS = "amend_watch_links"
    private const val NAME = "links"
    const val QR_PREFIX = "amend-watch:1:"

    private val _version = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Changes whenever a watch is linked or unlinked (for the settings screen). */
    val version: kotlinx.coroutines.flow.StateFlow<Int> = _version

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun parse(qr: String): Pair<String, ByteArray>? {
        if (!qr.startsWith(QR_PREFIX)) return null
        val rest = qr.removePrefix(QR_PREFIX)
        val node = rest.substringBeforeLast(":", "")
        val key = runCatching { android.util.Base64.decode(rest.substringAfterLast(":"), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING) }.getOrNull()
        if (node.isBlank() || node.length > 128 || key == null || key.size != 32) return null
        return node to key
    }

    @Synchronized
    fun all(c: Context): List<Link> = SealedPrefs.getSet(prefs(c), NAME).mapNotNull { line ->
        val f = line.split('|')
        if (f.size < 4) null else runCatching {
            Link(f[0], android.util.Base64.decode(f[1], android.util.Base64.NO_WRAP), f[2], f[3].toLong())
        }.getOrNull()
    }.sortedBy { it.at }

    @Synchronized
    private fun write(c: Context, links: List<Link>) {
        SealedPrefs.putSet(prefs(c), NAME, links.map { l ->
            listOf(l.node, android.util.Base64.encodeToString(l.key, android.util.Base64.NO_WRAP), l.name.replace("|", " ").take(60), l.at.toString()).joinToString("|")
        }.toSet())
        _version.value++
    }

    fun add(c: Context, link: Link) = write(c, all(c).filter { it.node != link.node } + link)
    fun remove(c: Context, node: String) = write(c, all(c).filter { it.node != node })
    fun clear(c: Context) { prefs(c).edit().clear().apply(); _version.value++ }

    fun mac(key: ByteArray, text: String): String {
        val m = javax.crypto.Mac.getInstance("HmacSHA256").apply { init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256")) }
        return android.util.Base64.encodeToString(m.doFinal(text.toByteArray(Charsets.UTF_8)), android.util.Base64.NO_WRAP)
    }

    fun sameMac(a: String, b: String) =
        java.security.MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** iv (12) + AES-256-GCM, bound to the data path it's stored at. */
    fun seal(key: ByteArray, path: String, text: String): String {
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.GCMParameterSpec(128, iv))
        c.updateAAD(path.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(iv + c.doFinal(text.toByteArray(Charsets.UTF_8)), android.util.Base64.NO_WRAP)
    }
}

/** Receives messages from the watch, even when amend isn't open on the phone. */
class WearMessageService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        WearSync.handle(this, event)
    }
}
