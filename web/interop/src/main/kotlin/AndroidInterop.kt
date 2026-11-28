import app.amend.messenger.core.crypto.SafetyCode
import app.amend.messenger.core.json.Json
import app.amend.messenger.core.nostr.Event
import app.amend.messenger.core.nostr.GiftWrap
import app.amend.messenger.core.nostr.KeyPair
import app.amend.messenger.core.nostr.Kinds
import app.amend.messenger.core.ratchet.Ratchet
import app.amend.messenger.core.ratchet.RatchetSealer
import app.amend.messenger.core.ratchet.RatchetStore
import java.io.File
import java.nio.file.Files
import java.util.Base64

/**
 * amend Web against the real Android code. The phones here are the Android app's own classes
 * (core/ratchet/Ratchet.kt, RatchetStore.kt, core/nostr/GiftWrap.kt, Event.kt, SafetyCode.kt,
 * compiled from app/src/main/java); the browser is amend Web's TypeScript (test/interop-peer.ts).
 * Every event crosses between them as Nostr JSON, exactly as it would through a relay.
 *
 * Account A has a phone (P) and links the browser (W). Account B has a phone (C).
 */

private var passed = 0
private fun check(ok: Boolean, what: String) {
    if (!ok) throw AssertionError("FAIL $what")
    passed++
    println("PASS $what")
}

private val dir: File = Files.createTempDirectory("android-interop").toFile()
private val webState = File(dir, "web.json").path
private var fileNo = 0

private fun web(vararg args: String): Map<String, Any?> {
    val cmd = listOf("node", System.getenv("WEB_PEER")) + args[0] + webState + args.drop(1)
    val p = ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val out = String(p.inputStream.readAllBytes())
    if (p.waitFor() != 0) throw AssertionError("FAIL web step ${args[0]}")
    @Suppress("UNCHECKED_CAST")
    return Json.parseObject(out)
}

private fun fileOf(ev: Event): String = File(dir, "ev${fileNo++}.json").also { it.writeText(ev.toJson()) }.path
private fun fileOf(map: Any?): String = File(dir, "ev${fileNo++}.json").also { it.writeText(Json.write(map)) }.path

@Suppress("UNCHECKED_CAST")
private fun eventOf(m: Any?): Event = Event.fromMap(m as Map<String, Any?>)

private object PlainSealer : RatchetSealer {
    override fun seal(plain: ByteArray) = plain
    override fun open(sealed: ByteArray) = sealed
}

/** The phone side of AmendRepository.addressFor / wrapsFor (protection on). */
private fun androidWrapsFor(r: Ratchet, keys: KeyPair, rumor: Event, who: String): List<Event> {
    val me = keys.publicKeyHex
    fun address(env: Event) = if (!r.mailboxReady(who, env)) who else r.mailboxFor(who) ?: who
    val protectedWraps = if (r.canReach(who)) r.encrypt(who, rumor).map { GiftWrap.wrap(it, keys, address(it)) } else emptyList()
    if (protectedWraps.isNotEmpty()) return protectedWraps
    if (who == me || r.isPinned(who)) return emptyList()
    return listOf(GiftWrap.wrap(rumor, keys, who))
}

/** The phone side of AmendRepository.handleWrap. */
private fun androidOpen(r: Ratchet, keys: KeyPair, wrap: Event): Event? {
    if (!wrap.isValid()) return null
    val me = keys.publicKeyHex
    val boxes = r.myMailboxes(null)
    val targets = wrap.tagValues("p")
    val box = if (me in targets) null else targets.firstNotNullOfOrNull { boxes[it] }
    if (me !in targets && box == null) return null
    val outer = runCatching { GiftWrap.unwrap(wrap, box?.second ?: keys, wrapVerified = true) }.getOrNull() ?: return null
    if (box != null && (outer.kind != Kinds.RATCHET_MESSAGE || outer.pubkey != box.first)) return null
    if (outer.kind != Kinds.RATCHET_MESSAGE) return outer
    return when (val o = r.decrypt(outer)) {
        is Ratchet.Opened.Message -> { r.commit(); o.inner }
        else -> null
    }
}

private fun webOpenAll(wraps: List<Any?>): List<Map<String, Any?>> =
    wraps.map { web("open", fileOf(it)) }.filter { it["kind"] == "rumor" }

private fun type(env: Event) = env.firstTag("type")

fun main() {
    val a = KeyPair.generate()
    val b = KeyPair.generate()
    val phoneA = Ratchet(a.publicKeyHex, RatchetStore(File(dir, "p.store"), PlainSealer)).also { it.maintain() }
    val phoneB = Ratchet(b.publicKeyHex, RatchetStore(File(dir, "c.store"), PlainSealer)).also { it.maintain() }

    // ---- linking: the browser gets A's nsec and A's ratchet identity from the link code
    val (identity, created) = phoneA.exportIdentity()
    val idPart = Base64.getUrlEncoder().withoutPadding().encodeToString(identity)
    val wBundle = eventOf(web("link", a.secretKey.joinToString("") { "%02x".format(it) }, idPart, created.toString()))
    // (a device id clash between two devices of one account is settled by the protocol; keep the test simple)
    val webDevice = (web("identity")["device"] as Number).toInt()
    if (webDevice == phoneA.deviceId) phoneA.store.changeDeviceId(if (webDevice == 1) 2 else 1)
    check(wBundle.isValid(), "Android verifies the browser's bundle event (Nostr id and signature)")
    check(phoneA.acceptBundle(wBundle) == Ratchet.BundleResult.Accepted, "A's phone accepts the browser as another device of the account")
    check(phoneA.devicesOf(a.publicKeyHex).size == 1, "A's phone can now send copies to the browser")
    check(phoneB.acceptBundle(wBundle) == Ratchet.BundleResult.FirstSeen, "B's phone accepts the browser's bundle (identity signature checks out)")
    check(phoneB.acceptBundle(phoneA.ownBundle(a)) == Ratchet.BundleResult.Accepted, "B's phone accepts A's phone with the same identity")
    check(web("accept", fileOf(phoneA.ownBundle(a)))["result"] == "accepted", "the browser accepts A's phone as its own other device")
    check(web("accept", fileOf(phoneB.ownBundle(b)))["result"] == "firstSeen", "the browser accepts B's bundle")
    check(phoneA.acceptBundle(phoneB.ownBundle(b)) == Ratchet.BundleResult.FirstSeen, "A's phone accepts B's bundle")

    // ---- 1. B writes to A: one protected wrap per device of A, a first message each
    val text1 = "হ্যালো from B's phone \"quoted\"\n\ttab 🌱 \\ backslash"
    val r1 = GiftWrap.rumor(b.publicKeyHex, Kinds.CHAT_MESSAGE, text1, listOf(listOf("p", a.publicKeyHex)))
    val w1 = androidWrapsFor(phoneB, b, r1, a.publicKeyHex)
    check(w1.size == 2, "B's phone makes one wrap for each of A's two devices")
    check(w1.all { it.firstTag("p") == a.publicKeyHex }, "first messages go to A's npub")
    val got1 = webOpenAll(w1.map { Json.parseObject(it.toJson()) })
    check(got1.size == 1 && got1[0]["content"] == text1 && got1[0]["secure"] == true, "the browser opens B's first message (special characters intact)")
    check(got1[0]["id"] == r1.id, "the browser computes the same event id as Android")
    check(w1.mapNotNull { androidOpen(phoneA, a, it) }.singleOrNull()?.content == text1, "A's phone opens its own copy")

    // ---- 2. the browser answers B, and copies the message to A's phone
    val sent = web("send", b.publicKeyHex, "reply from the browser")
    @Suppress("UNCHECKED_CAST") val toB = (sent["wraps"] as List<Any?>).map(::eventOf)
    @Suppress("UNCHECKED_CAST") val toSelf = (sent["self"] as List<Any?>).map(::eventOf)
    check(toB.size == 1 && toB.all { it.isValid() }, "the browser makes one valid wrap for B's phone")
    check(toB.mapNotNull { androidOpen(phoneB, b, it) }.singleOrNull()?.content == "reply from the browser", "B's phone opens the browser's message")
    check(toSelf.size == 1, "the browser copies its message to A's phone")
    val copy = toSelf.mapNotNull { androidOpen(phoneA, a, it) }.singleOrNull()
    check(copy?.content == "reply from the browser" && copy.pubkey == a.publicKeyHex, "A's phone opens the copy as its own message")

    // ---- 3. B writes again: the browser answered, so its wrap goes to a mailbox, not A's npub
    val r3 = GiftWrap.rumor(b.publicKeyHex, Kinds.CHAT_MESSAGE, "second from B", listOf(listOf("p", a.publicKeyHex)))
    val w3 = androidWrapsFor(phoneB, b, r3, a.publicKeyHex)
    check(w3.size == 2, "again one wrap per device")
    val boxed = w3.filter { it.firstTag("p") != a.publicKeyHex }
    check(boxed.size == 1, "the wrap for the browser goes to a mailbox (A's npub is not on it)")
    val got3 = webOpenAll(w3.map { Json.parseObject(it.toJson()) })
    check(got3.size == 1 && got3[0]["content"] == "second from B", "the browser finds and opens the mailbox message")
    check(w3.mapNotNull { androidOpen(phoneA, a, it) }.singleOrNull()?.content == "second from B", "A's phone still gets its copy")

    // ---- 4. the browser writes to B again: now to B's mailbox
    val sent4 = web("send", b.publicKeyHex, "browser, second")
    @Suppress("UNCHECKED_CAST") val toB4 = (sent4["wraps"] as List<Any?>).map(::eventOf)
    check(toB4.size == 1 && toB4[0].firstTag("p") != b.publicKeyHex, "the browser's next message goes to B's mailbox")
    check(toB4.mapNotNull { androidOpen(phoneB, b, it) }.singleOrNull()?.content == "browser, second", "B's phone finds and opens it")

    // ---- 5. A's phone and the browser show B the same security code as B's phone shows A
    val codeB = SafetyCode.of(b.publicKeyHex, a.publicKeyHex, phoneB.ownIdentity(), phoneB.trustedIdentityOf(a.publicKeyHex))
    val codeA = SafetyCode.of(a.publicKeyHex, b.publicKeyHex, phoneA.ownIdentity(), phoneA.trustedIdentityOf(b.publicKeyHex))
    check(codeA == codeB, "both phones show the same security code")
    check(web("safety", b.publicKeyHex)["code"] == codeB, "the browser shows the same security code (v2, with ratchet identities)")

    // ---- 6. a forged bundle for A (a stolen nsec, another identity) is caught by everyone
    val thief = Ratchet(a.publicKeyHex, RatchetStore(File(dir, "thief.store"), PlainSealer)).also { it.maintain() }
    check(web("accept", fileOf(thief.ownBundle(a)))["result"] == "ownConflict", "the browser warns about another identity on its own account")
    check(phoneB.acceptBundle(thief.ownBundle(a)) == Ratchet.BundleResult.IdentityChanged, "B's phone sees A's security code change")

    println("ALL $passed ANDROID CHECKS PASSED")
}
