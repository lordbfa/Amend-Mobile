package app.amend.messenger

import app.amend.messenger.util.CrashLog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    @Test
    fun errorMessagesLoseKeysAddressesAndPlaces() {
        val hex = "a".repeat(64)
        val npub = "npub1" + "qpzry9x8gf2tvdw0s3jn54khce6mua7l".repeat(2)
        val trace = """
            java.lang.IllegalStateException: no session for $hex at 60.1699123,24.9384123 via 10.0.0.12 from $npub
            	at app.amend.messenger.util.CallManager.answer(CallManager.kt:380)
            Caused by: java.io.IOException: user@example.com sent bad data
        """.trimIndent()
        val out = CrashLog.redact(trace)
        assertFalse(out.contains(hex))
        assertFalse(out.contains("60.1699123"))
        assertFalse(out.contains("10.0.0.12"))
        assertFalse(out.contains(npub))
        assertFalse(out.contains("user@example.com"))
        // where it happened stays readable
        assertTrue(out.contains("IllegalStateException"))
        assertTrue(out.contains("at app.amend.messenger.util.CallManager.answer(CallManager.kt:380)"))
        assertTrue(out.contains("Caused by: java.io.IOException"))
    }
}
