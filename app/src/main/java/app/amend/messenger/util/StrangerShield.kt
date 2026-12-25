package app.amend.messenger.util

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.amend.messenger.data.ChatMessage
import app.amend.messenger.data.Conversation
import app.amend.messenger.data.MessageType

/**
 * Protection from strangers' messages.
 *
 * - "Only people I accept can message me" drops every message from someone you haven't accepted
 *   (or written to), the same shield under-18s always have.
 * - A message request that carries a photo, video, voice message or file is filtered: it goes
 *   to "Filtered requests", makes no notification and shows nothing until you choose to look.
 *   That's how unwanted explicit pictures from new accounts usually arrive.
 */
object StrangerShield {
    private const val PREFS = "amend_privacy"
    private const val KEY = "only_accepted"

    var onlyAccepted by mutableStateOf(false)
        private set

    fun load(context: Context) {
        onlyAccepted = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun set(context: Context, on: Boolean) {
        onlyAccepted = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        apply(context)
    }

    /** The repository drops strangers when either this switch or the under-18 shield is on. */
    fun apply(context: Context) {
        (context.applicationContext as? app.amend.messenger.AmendApp)?.repository?.value?.blockStrangers =
            onlyAccepted || AgeCheck.shielded
    }

    private val MEDIA = setOf(MessageType.FILE, MessageType.VIDEO, MessageType.VOICE, MessageType.ECO_PROOF, MessageType.LIVE)

    fun isMedia(m: ChatMessage) = !m.fromMe && m.type in MEDIA

    /** A request (nobody accepted, nothing written back) that sent any media. */
    fun isFiltered(c: Conversation, accepted: Boolean): Boolean =
        !accepted && c.messages.none { it.fromMe } && c.messages.any { isMedia(it) }
}
