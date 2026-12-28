package app.amend.messenger.util

import android.app.Activity
import android.content.Context
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import app.amend.messenger.core.nostr.KeyPair
import kotlinx.coroutines.CancellationException

/**
 * Keeps the backup key in the phone's password manager (Google Password Manager, Bitwarden…),
 * through Android's Credential Manager. Only ever when the user asks: Android shows its own
 * sheet first, and amend itself sends the key nowhere.
 */
object KeyBackup {
    /** Cleared on sign-out (AmendApp.wipeIdentityTraces), so a new identity is reminded again. */
    const val PREFS = "amend_key_backup"
    private const val KEY_REMINDED = "reminded"

    enum class Saved { YES, CANCELLED, FAILED }

    /** What came back from the password manager: [secret] is null when there was nothing. */
    data class Found(val secret: String?, val cancelled: Boolean = false)

    fun reminded(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_REMINDED, false)

    fun setReminded(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_REMINDED, true).apply()
    }

    /** The name of the entry: the short public ID, so two identities never overwrite each other. */
    fun entryName(npub: String): String = "amend " + npub.take(12) + "…" + npub.takeLast(6)

    suspend fun save(activity: Activity, keys: KeyPair): Saved = try {
        CredentialManager.create(activity)
            .createCredential(activity, CreatePasswordRequest(id = entryName(keys.npub), password = keys.nsec))
        Saved.YES
    } catch (e: CancellationException) {
        throw e
    } catch (e: CreateCredentialCancellationException) {
        Saved.CANCELLED
    } catch (e: Exception) {
        // no password manager on this phone, or it refused
        Saved.FAILED
    }

    suspend fun find(activity: Activity): Found = try {
        val answer = CredentialManager.create(activity)
            .getCredential(activity, GetCredentialRequest(listOf(GetPasswordOption())))
        Found((answer.credential as? PasswordCredential)?.password)
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        Found(null, cancelled = true)
    } catch (e: Exception) {
        Found(null)
    }
}
