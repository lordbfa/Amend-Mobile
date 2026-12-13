package app.amend.wear

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import com.google.android.gms.wearable.Wearable
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Linking this watch to amend on a phone. The watch makes a random 32-byte key and shows it,
 * with its own Wear OS node id, as a QR code. amend on the phone scans it and answers over the
 * Wear OS data layer with a proof that it saw the key. From then on everything between the two
 * is sealed with that key (AES-256-GCM, HMAC-SHA256): another phone or app on the same watch
 * connection can't read the chats or send replies as you. Unlinking forgets the key.
 *
 * QR: amend-watch:1:<node id>:<key, base64url>
 */
object WatchPairing {
    const val QR_PREFIX = "amend-watch:1:"
    const val PAIRED_PATH = "/amend/paired"
    const val UNPAIRED_PATH = "/amend/unpaired"
    private const val PREFS = "amend_watch_link"

    private val _linked = MutableStateFlow<Boolean?>(null)
    /** null until read from storage. */
    val linked: StateFlow<Boolean?> = _linked.asStateFlow()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): Boolean = prefs(c).getBoolean("linked", false).also { _linked.value = it }

    /** The key for this watch; a new one is made until a phone has linked with it. */
    fun key(c: Context): ByteArray {
        prefs(c).getString("key", null)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val k = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("key", Base64.encodeToString(k, Base64.NO_WRAP)).apply()
        return k
    }

    fun phoneNode(c: Context): String? = prefs(c).getString("phone", null)

    suspend fun qrText(c: Context): String {
        val node = Wearable.getNodeClient(c).localNode.await().id
        return QR_PREFIX + node + ":" + Base64.encodeToString(key(c), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun qrBitmap(text: String, size: Int): Bitmap {
        val m = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, size, size,
            mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
        )
        val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    fun mac(key: ByteArray, text: String): String {
        val m = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
        return Base64.encodeToString(m.doFinal(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun sameMac(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    /** The phone scanned our code. */
    suspend fun onPaired(c: Context, phone: String, data: ByteArray) {
        val proof = runCatching { JSONObject(String(data, Charsets.UTF_8)).getString("proof") }.getOrNull() ?: return
        val me = runCatching { Wearable.getNodeClient(c).localNode.await().id }.getOrNull() ?: return
        if (!sameMac(proof, mac(key(c), "amend-watch-paired:$me"))) return
        prefs(c).edit().putBoolean("linked", true).putString("phone", phone).apply()
        _linked.value = true
    }

    /** The phone unlinked us (or the person did it here): forget the key and what we were shown. */
    suspend fun onUnpaired(c: Context, data: ByteArray) {
        val proof = runCatching { JSONObject(String(data, Charsets.UTF_8)).getString("proof") }.getOrNull() ?: return
        val me = runCatching { Wearable.getNodeClient(c).localNode.await().id }.getOrNull() ?: return
        if (!sameMac(proof, mac(key(c), "amend-watch-unpaired:$me"))) return
        forget(c)
    }

    fun forget(c: Context) {
        prefs(c).edit().clear().apply()
        WatchStore.clear(c)
        _linked.value = false
    }

    /** A sealed state from the phone: iv (12) + AES-GCM, bound to its data path. */
    fun open(c: Context, path: String, box: String): String? = runCatching {
        val blob = Base64.decode(box, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key(c), "AES"), GCMParameterSpec(128, blob, 0, 12))
        cipher.updateAAD(path.toByteArray(Charsets.UTF_8))
        String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8)
    }.getOrNull()

    /** A request to the phone, signed so only this watch can make it. */
    fun signed(c: Context, path: String, body: JSONObject): ByteArray {
        val p = body.toString()
        return JSONObject().put("p", p).put("mac", mac(key(c), "$path\n$p")).toString().toByteArray(Charsets.UTF_8)
    }
}
