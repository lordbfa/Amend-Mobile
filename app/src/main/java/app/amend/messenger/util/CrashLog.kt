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
            append(trace)
        }.take(MAX_CHARS)
    }

    /** The details of the last time amend closed, if it did. */
    fun read(context: Context): String? = runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
