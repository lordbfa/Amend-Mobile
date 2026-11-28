import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.signal.libsignal.protocol.IdentityKey;
import org.signal.libsignal.protocol.IdentityKeyPair;
import org.signal.libsignal.protocol.SessionBuilder;
import org.signal.libsignal.protocol.SessionCipher;
import org.signal.libsignal.protocol.SignalProtocolAddress;
import org.signal.libsignal.protocol.ecc.ECKeyPair;
import org.signal.libsignal.protocol.ecc.ECPublicKey;
import org.signal.libsignal.protocol.kem.KEMKeyPair;
import org.signal.libsignal.protocol.kem.KEMKeyType;
import org.signal.libsignal.protocol.kem.KEMPublicKey;
import org.signal.libsignal.protocol.message.CiphertextMessage;
import org.signal.libsignal.protocol.message.PreKeySignalMessage;
import org.signal.libsignal.protocol.message.SignalMessage;
import org.signal.libsignal.protocol.state.KyberPreKeyRecord;
import org.signal.libsignal.protocol.state.PreKeyBundle;
import org.signal.libsignal.protocol.state.PreKeyRecord;
import org.signal.libsignal.protocol.state.SignedPreKeyRecord;
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The gate for amend Web: libsignal compiled to WebAssembly (the browser) must talk to the JVM
 * libsignal 0.86.5 that the Android app uses, in both directions, with PQXDH (Kyber-1024).
 * The JVM plays the phone; peer.mjs plays the browser, its store saved to a file between steps.
 */
public class Interop {
    static int passed = 0;

    static JsonObject web(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("node", System.getenv("PEER")));
        cmd.addAll(Arrays.asList(args));
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        String out = new String(p.getInputStream().readAllBytes(), UTF_8);
        if (p.waitFor() != 0) throw new RuntimeException("web step failed: " + args[0]);
        return JsonParser.parseString(out).getAsJsonObject();
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAIL " + what);
        passed++;
        System.out.println("PASS " + what);
    }

    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }
    static String str(JsonObject o, String k) { return o.get(k).getAsString(); }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("interop");
        String w = dir.resolve("web.json").toString();

        // ---- 1. The phone starts a chat with the browser (the browser's bundle, phone sends first)
        JsonObject wb = web("init", w, "4242");
        IdentityKeyPair phoneId = IdentityKeyPair.generate();
        InMemorySignalProtocolStore phone = new InMemorySignalProtocolStore(phoneId, 1111);
        SignalProtocolAddress webAddr = new SignalProtocolAddress("web", 7);
        JsonObject spk = wb.getAsJsonObject("spk"), kpk = wb.getAsJsonObject("kpk");
        JsonObject pick = wb.getAsJsonArray("pk").get(1).getAsJsonObject();
        PreKeyBundle bundle = new PreKeyBundle(
            wb.get("reg").getAsInt(), 7,
            pick.get("id").getAsInt(), new ECPublicKey(unb64(str(pick, "k"))),
            spk.get("id").getAsInt(), new ECPublicKey(unb64(str(spk, "k"))), unb64(str(spk, "s")),
            new IdentityKey(unb64(str(wb, "ik"))),
            kpk.get("id").getAsInt(), new KEMPublicKey(unb64(str(kpk, "k"))), unb64(str(kpk, "s")));
        new SessionBuilder(phone, webAddr).process(bundle);
        SessionCipher toWeb = new SessionCipher(phone, webAddr);

        CiphertextMessage m1 = toWeb.encrypt("1 from the phone".getBytes(UTF_8));
        check(m1.getType() == CiphertextMessage.PREKEY_TYPE, "the phone's first message is a prekey message");
        check(str(web("prekeyIdentity", w, b64(m1.serialize())), "ik").equals(b64(phoneId.getPublicKey().serialize())),
            "the browser reads the sender's identity in a first message");
        JsonObject d1 = web("decrypt", w, "phone", "3", "prekey", b64(m1.serialize()));
        check(d1.has("text") && str(d1, "text").equals("1 from the phone"),
            "the browser opens the phone's first message (PQXDH with Kyber-1024)");
        check(str(web("trusted", w, "phone"), "ik").equals(b64(phoneId.getPublicKey().serialize())),
            "the browser recorded the phone's identity");
        check(web("fresh", w).getAsJsonArray("pk").size() == 2, "the used one-time prekey leaves the next bundle");

        JsonObject e2 = web("encrypt", w, "phone", "3", "2 from the browser");
        check(str(e2, "type").equals("msg"), "the browser's reply is a normal message");
        byte[] p2 = toWeb.decrypt(new SignalMessage(unb64(str(e2, "c"))));
        check(new String(p2, UTF_8).equals("2 from the browser"), "the phone opens the browser's reply");

        CiphertextMessage m3 = toWeb.encrypt("3".getBytes(UTF_8));
        CiphertextMessage m4 = toWeb.encrypt("4".getBytes(UTF_8));
        check(str(web("decrypt", w, "phone", "3", "msg", b64(m4.serialize())), "text").equals("4"), "out of order: 4 before 3");
        check(str(web("decrypt", w, "phone", "3", "msg", b64(m3.serialize())), "text").equals("3"), "out of order: then 3");
        JsonObject again = web("decrypt", w, "phone", "3", "msg", b64(m3.serialize()));
        check(again.has("error") && str(again, "error").equals("duplicate"), "a message seen before is reported as a duplicate");

        for (int i = 0; i < 4; i++) {
            JsonObject e = web("encrypt", w, "phone", "3", "web " + i);
            check(new String(toWeb.decrypt(new SignalMessage(unb64(str(e, "c")))), UTF_8).equals("web " + i), "ratchet step web→phone " + i);
            CiphertextMessage m = toWeb.encrypt(("phone " + i).getBytes(UTF_8));
            check(str(web("decrypt", w, "phone", "3", "msg", b64(m.serialize())), "text").equals("phone " + i), "ratchet step phone→web " + i);
        }

        // ---- 2. The browser starts a chat with a phone (the phone's bundle, browser sends first)
        IdentityKeyPair bobId = IdentityKeyPair.generate();
        InMemorySignalProtocolStore bob = new InMemorySignalProtocolStore(bobId, 2222);
        long now = System.currentTimeMillis();
        ECKeyPair spkKp = ECKeyPair.generate();
        byte[] spkSig = bobId.getPrivateKey().calculateSignature(spkKp.getPublicKey().serialize());
        bob.storeSignedPreKey(5, new SignedPreKeyRecord(5, now, spkKp, spkSig));
        KEMKeyPair kyber = KEMKeyPair.generate(KEMKeyType.KYBER_1024);
        byte[] kyberSig = bobId.getPrivateKey().calculateSignature(kyber.getPublicKey().serialize());
        bob.storeKyberPreKey(6, new KyberPreKeyRecord(6, now, kyber, kyberSig));
        ECKeyPair oneTime = ECKeyPair.generate();
        bob.storePreKey(9, new PreKeyRecord(9, oneTime));
        JsonObject bb = new JsonObject();
        bb.addProperty("reg", 2222);
        bb.addProperty("ik", b64(bobId.getPublicKey().serialize()));
        JsonObject bs = new JsonObject(); bs.addProperty("id", 5); bs.addProperty("k", b64(spkKp.getPublicKey().serialize())); bs.addProperty("s", b64(spkSig));
        JsonObject bk = new JsonObject(); bk.addProperty("id", 6); bk.addProperty("k", b64(kyber.getPublicKey().serialize())); bk.addProperty("s", b64(kyberSig));
        JsonObject bp = new JsonObject(); bp.addProperty("id", 9); bp.addProperty("k", b64(oneTime.getPublicKey().serialize()));
        bb.add("spk", bs); bb.add("kpk", bk); bb.add("pick", bp);
        Path bundleFile = dir.resolve("bob-bundle.json");
        Files.writeString(bundleFile, bb.toString());

        String w2 = dir.resolve("web2.json").toString();
        web("init", w2, "5151");
        check(web("process", w2, "bob", "2", bundleFile.toString()).get("session").getAsBoolean(), "the browser builds a session from a phone's bundle");
        JsonObject f1 = web("encrypt", w2, "bob", "2", "hello from the browser");
        check(str(f1, "type").equals("prekey"), "the browser's first message is a prekey message");
        SignalProtocolAddress web2Addr = new SignalProtocolAddress("web2", 4);
        SessionCipher toWeb2 = new SessionCipher(bob, web2Addr);
        byte[] q1 = toWeb2.decrypt(new PreKeySignalMessage(unb64(str(f1, "c"))));
        check(new String(q1, UTF_8).equals("hello from the browser"), "the phone opens the browser's first message (PQXDH with Kyber-1024)");
        check(b64(bob.getIdentity(web2Addr).serialize()).equals(str(web("identity", w2), "ik")), "the phone recorded the browser's identity");
        CiphertextMessage r1 = toWeb2.encrypt("hello back".getBytes(UTF_8));
        check(str(web("decrypt", w2, "bob", "2", "msg", b64(r1.serialize())), "text").equals("hello back"), "the browser opens the phone's reply");
        JsonObject f2 = web("encrypt", w2, "bob", "2", "after the reply");
        check(str(f2, "type").equals("msg"), "after a reply the browser sends normal messages");
        check(new String(toWeb2.decrypt(new SignalMessage(unb64(str(f2, "c")))), UTF_8).equals("after the reply"), "the phone opens it");

        // ---- 3. Bundle signatures and mailbox keys use the same identity maths
        String ikWeb = str(web("identity", w), "ik");
        String body = "amend-ratchet-bundle-v1\nnpub\n7\n{\"v\":1}";
        byte[] webSig = unb64(str(web("sign", w, body), "s"));
        check(new IdentityKey(unb64(ikWeb)).getPublicKey().verifySignature(body.getBytes(UTF_8), webSig), "the phone verifies the browser's bundle signature");
        byte[] phoneSig = phoneId.getPrivateKey().calculateSignature(body.getBytes(UTF_8));
        check(web("verify", w, b64(phoneId.getPublicKey().serialize()), body, b64(phoneSig)).get("ok").getAsBoolean(), "the browser verifies the phone's bundle signature");
        check(!web("verify", w, b64(phoneId.getPublicKey().serialize()), body + "x", b64(phoneSig)).get("ok").getAsBoolean(), "the browser rejects a changed bundle");
        byte[] phoneShared = phoneId.getPrivateKey().calculateAgreement(new IdentityKey(unb64(ikWeb)).getPublicKey());
        check(str(web("agree", w, b64(phoneId.getPublicKey().serialize())), "k").equals(b64(phoneShared)), "both sides derive the same mailbox secret");

        System.out.println("ALL " + passed + " CHECKS PASSED");
    }
}
