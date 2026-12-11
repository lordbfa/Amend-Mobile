package app.amend.messenger.util

import android.content.Context
import android.os.Build
import app.amend.messenger.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * If amend ever closes because of an error, the error's technical details (where in the code it
 * happened, never any message or key) are kept in one small file on this phone. Next time amend
 * opens it offers to share them, so the problem can be found and fixed. Nothing is sent by itself.
 */
object CrashLog {
    private const val FILE = "last-crash.txt"
    private const val MAX_CHARS = 20_000

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file(app).writeText(describe(thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun describe(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            append("amend ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
            append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append("time ").append(System.currentTimeMillis()).append(", thread ").append(thread.name).append("\n\n")
            append(redact(trace))
        }.take(MAX_CHARS)
    }

    private val frame = Regex("\\s*at [\\w$.<>/-]+\\([\\w$.-]*(:\\d+)?\\)")

    private val secrets = listOf(
        // keys, ids and signatures (hex), and Nostr keys or links (npub, nsec, nprofile, nevent…)
        Regex("\\b[0-9a-fA-F]{32,}\\b"),
        Regex("\\b(npub|nsec|nprofile|nevent|naddr|note|ncryptsec)1[02-9ac-hj-np-z]{20,}\\b"),
        // long base64 (sealed data, SDP fingerprints, tokens)
        Regex("[A-Za-z0-9+/_-]{40,}={0,2}"),
        // addresses: e-mail, IPv4, IPv6
        Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+"),
        Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b"),
        Regex("\\b([0-9a-fA-F]{1,4}:){3,7}[0-9a-fA-F]{1,4}\\b"),
        // coordinates (SOS, live location, eco reports)
        Regex("-?\\d{1,3}\\.\\d{4,}"),
    )

    /**
     * The trace says where the error happened; an error's message can still carry data (a key,
     * an address, a place). Those are blanked before anything is written.
     */
    internal fun redact(text: String): String = text.lineSequence().joinToString("\n") { line ->
        // "at app.amend…(File.kt:42)" lines are code locations only; everything else is cleaned
        if (frame.matches(line)) line
        else secrets.fold(line.take(400)) { acc, re -> re.replace(acc, "[…]") }
    }

    /** The details of the last time amend closed, if it did. */
    fun read(context: Context): String? = runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
