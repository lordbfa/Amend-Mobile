package app.amend.wear

import android.content.Context
import android.net.Uri
import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class WatchMessage(val id: String, val me: Boolean, val text: String, val at: Long, val pending: Boolean = false)

data class WatchChat(
    val peer: String,
    val name: String,
    val unread: Int,
    val last: String,
    val lastFromMe: Boolean,
    val time: Long,
    val messages: List<WatchMessage>?,
)

data class WatchState(
    val chats: List<WatchChat> = emptyList(),
    val trees: Int = 0,
    val points: Int = 0,
    val growing: Int = 0,
    val perTree: Int = 100,
    /** The planted trees' seeds (newest last), so they're drawn as on the phone. */
    val seeds: List<String> = emptyList(),
    /** The seed of the tree growing now. */
    val growSeed: String? = null,
    val streak: Int = 0,
    val stepsToday: Int = 0,
    val stepsGoal: Int = 8_000,
    val km: Double = 0.0,
    val stepsEnabled: Boolean = true,
    val updatedAt: Long = 0,
)

/** What the phone last told the watch, kept on the watch so the app and tile open instantly. */
object WatchStore {
    /** The phone writes this watch's sealed state at /amend/state/<watch node id>. */
    const val STATE_PREFIX = "/amend/state/"
    private const val PREFS = "amend_watch"

    private val _state = MutableStateFlow<WatchState?>(null)
    val state: StateFlow<WatchState?> = _state.asStateFlow()

    fun load(context: Context): WatchState? {
        _state.value?.let { return it }
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("json", null) ?: return null
        val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("at", 0)
        return runCatching { parse(json, at) }.getOrNull()?.also { _state.value = it }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _state.value = null
        runCatching { TileService.getUpdater(context).requestUpdate(ForestTileService::class.java) }
    }

    /** A sealed state from the phone; anything not sealed with this watch's key is ignored. */
    fun receive(context: Context, path: String, box: String?, at: Long) {
        if (box == null || WatchPairing.linked.value != true && !WatchPairing.load(context)) return
        WatchPairing.open(context, path, box)?.let { save(context, it, at) }
    }

    fun save(context: Context, json: String, at: Long) {
        val s = runCatching { parse(json, at) }.getOrNull() ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("json", json).putLong("at", at).apply()
        _state.value = s
        runCatching { TileService.getUpdater(context).requestUpdate(ForestTileService::class.java) }
    }

    /** Show a reply right away, before the phone confirms it in the next update. */
    fun addPending(peer: String, text: String) {
        _state.update { s ->
            s?.copy(chats = s.chats.map { c ->
                if (c.peer != peer) c else c.copy(
                    last = text, lastFromMe = true, unread = 0,
                    messages = (c.messages ?: emptyList()) + WatchMessage("pending-${System.nanoTime()}", true, text, System.currentTimeMillis() / 1000, pending = true),
                )
            })
        }
    }

    fun markReadLocally(peer: String) {
        _state.update { s -> s?.copy(chats = s.chats.map { if (it.peer == peer) it.copy(unread = 0) else it }) }
    }

    /** Read the latest state the phone published (used when the app opens). */
    suspend fun fetch(context: Context) {
        val items = Wearable.getDataClient(context)
            .getDataItems(Uri.parse("wear://*$STATE_PREFIX"), com.google.android.gms.wearable.DataClient.FILTER_PREFIX).await()
        try {
            items.forEach { item ->
                val map = DataMapItem.fromDataItem(item).dataMap
                receive(context, item.uri.path.orEmpty(), map.getString("box"), map.getLong("at"))
            }
        } finally {
            items.release()
        }
    }

    private fun parse(json: String, at: Long): WatchState {
        val o = JSONObject(json)
        val forest = o.optJSONObject("forest") ?: JSONObject()
        val steps = o.optJSONObject("steps") ?: JSONObject()
        val arr = o.optJSONArray("chats")
        val chats = (0 until (arr?.length() ?: 0)).map { i ->
            val c = arr!!.getJSONObject(i)
            val msgs = c.optJSONArray("messages")?.let { m ->
                (0 until m.length()).map { j ->
                    val x = m.getJSONObject(j)
                    WatchMessage(x.optString("id"), x.optBoolean("me"), x.optString("t"), x.optLong("at"))
                }
            }
            WatchChat(
                peer = c.optString("peer"), name = c.optString("name"), unread = c.optInt("unread"),
                last = c.optString("last"), lastFromMe = c.optBoolean("lastFromMe"), time = c.optLong("time"), messages = msgs,
            )
        }
        return WatchState(
            chats = chats,
            trees = forest.optInt("trees"), points = forest.optInt("points"), growing = forest.optInt("growing"),
            perTree = forest.optInt("perTree", 100).coerceAtLeast(1), streak = forest.optInt("streak"),
            seeds = forest.optJSONArray("seeds")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            growSeed = forest.optString("growSeed").takeIf { it.length >= 6 },
            stepsToday = steps.optInt("today"), stepsGoal = steps.optInt("goal", 8_000).coerceAtLeast(1),
            km = steps.optDouble("km", 0.0), stepsEnabled = steps.optBoolean("enabled", true),
            updatedAt = at,
        )
    }
}

/** Talks to amend on the phone this watch is linked to. Every request is signed with the link key. */
object PhoneLink {
    private const val PHONE_CAPABILITY = "amend_phone"
    const val UNLINK_PATH = "/amend/unlink"

    private suspend fun send(context: Context, path: String, body: JSONObject): Boolean {
        if (WatchPairing.linked.value != true && !WatchPairing.load(context)) return false
        val bytes = WatchPairing.signed(context, path, body)
        // The phone that linked this watch is known by its node id: send straight to it.
        // (Looking it up by capability can come back empty even when the phone is right there.)
        val linked = WatchPairing.phoneNode(context)
        if (linked != null) {
            val direct = runCatching { Wearable.getMessageClient(context).sendMessage(linked, path, bytes).await() }.isSuccess
            if (direct) return true
        }
        val nodes = buildSet {
            runCatching {
                Wearable.getCapabilityClient(context).getCapability(PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
            }.getOrNull()?.forEach { add(it.id) }
            runCatching { Wearable.getNodeClient(context).connectedNodes.await() }.getOrNull()?.forEach { add(it.id) }
        }.filter { linked == null || it == linked }
        if (nodes.isEmpty()) return false
        return nodes.map { n -> runCatching { Wearable.getMessageClient(context).sendMessage(n, path, bytes).await() }.isSuccess }.any { it }
    }

    suspend fun reply(context: Context, peer: String, text: String): Boolean =
        send(context, "/amend/send", JSONObject().put("peer", peer).put("text", text))

    suspend fun markRead(context: Context, peer: String) = send(context, "/amend/read", JSONObject().put("peer", peer))

    suspend fun refresh(context: Context) = send(context, "/amend/refresh", JSONObject())

    /** Unlink from the watch: tell the phone (if it's near), then forget the key here either way. */
    suspend fun unlink(context: Context) {
        runCatching { send(context, UNLINK_PATH, JSONObject()) }
        WatchPairing.forget(context)
    }
}

/** Receives updates from the phone, even when the watch app is closed (keeps the tile fresh). */
class WatchDataService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            val path = e.dataItem.uri.path.orEmpty()
            if (e.type == DataEvent.TYPE_CHANGED && path.startsWith(WatchStore.STATE_PREFIX)) {
                val map = DataMapItem.fromDataItem(e.dataItem).dataMap
                WatchStore.receive(this, path, map.getString("box"), map.getLong("at"))
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        val data = event.data ?: return
        if (data.size > 4096) return
        runBlocking {
            when (event.path) {
                WatchPairing.PAIRED_PATH -> WatchPairing.onPaired(this@WatchDataService, event.sourceNodeId, data)
                WatchPairing.UNPAIRED_PATH -> WatchPairing.onUnpaired(this@WatchDataService, data)
            }
        }
        if (event.path == WatchPairing.PAIRED_PATH && WatchPairing.linked.value == true) {
            runBlocking { runCatching { PhoneLink.refresh(this@WatchDataService) } }
        }
    }
}
