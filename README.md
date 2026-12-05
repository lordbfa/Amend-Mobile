# amend 🌱

**Private messages that grow a forest.**

amend is a decentralised, end-to-end encrypted messenger for Android with an
environmental heart. Every conversation grows a shared garden, your activity
grows a personal forest, and the app is honest about its own carbon footprint
— then helps you offset far more of it with small real-world actions.

**[Get amend on Google Play](https://play.google.com/store/apps/details?id=app.amend.messenger)** · [getamend.app](https://getamend.app)

amend is written from scratch. It is built on the open [Nostr](https://nostr.com)
protocol, so there are no accounts, phone numbers or company servers.

## Features

**Messaging**
- End-to-end encrypted private messages (NIP-17 gift wraps + NIP-44 v2 encryption).
  Relays can't see who sent a message, when exactly, or what it says.
- **Full protection** (on by default since 4.7.0): chats between two amend users run the
  Signal Protocol (PQXDH + Double Ratchet, via libsignal) inside NIP-17, with new keys for
  every message — forward secrecy and post-compromise security. Since 4.8.0 protected
  messages go to private weekly **mailboxes**, so stored gift wraps don't name the recipient.
  Details: [docs/RATCHET.md](docs/RATCHET.md).
- No sign-up: your identity is a key pair that lives only on your phone,
  encrypted at rest with the Android Keystore.
- Works through several independent relays at once; add or remove your own.
- Compatible with other NIP-17 apps (e.g. 0xchat, Amethyst) — same keys; those chats use
  plain NIP-44 and say so.
- Group chats, disappearing messages (NIP-40), replies (drag a bubble sideways), reactions
  (long-press or double-tap), message requests with accept/block, pinning, retry for failed sends.
- Photos, videos, voice messages and files, encrypted with AES-256-GCM before upload
  (photo location data removed).
- Voice and video calls (WebRTC, DTLS-SRTP), with an option to hide your IP address.
- **Stories**: photos and videos for your contacts, with text written on the photo and
  captions on videos.
- **Offline mesh**: with no internet, messages travel phone to phone over Bluetooth / Wi-Fi
  to nearby amend users.
- On-device translation of messages.
- 15 languages, including Bangla, Arabic and Urdu (right to left).

**Safety**
- **SOS**: alerts your chosen contacts with your location; a practice mode sends nothing.
  An SOS never waits for Tor.
- Weather and air alerts for where you are (MET Norway and Open-Meteo).

**Eco**
- **Personal forest** – points from mindful activity grow procedurally drawn trees.
  Message points are capped daily, so the forest rewards meaningful use, not spam.
- **Shared gardens** – every chat grows its own plant; both people see the exact same one
  (derived from both keys and the message count, nothing extra is synced).
- **Daily eco challenges** – small actions (energy, transport, food, waste, water, digital,
  nature). Complete one, or send it to a friend as an interactive challenge card.
- **Community eco map** – report problems such as burning rubbish or a blocked drain, and
  real trees you planted, which friends can verify.
- **Steps** – an optional daily step goal and a monthly walking report.
- **Animal welfare** – keep your animals' details and photos, and share a photo straight
  to your story.
- **Impact dashboard** – amend counts the bytes it sends and receives and estimates the CO₂,
  with its assumptions shown, next to the CO₂ your challenges avoided. Achievements for both.
- **Carbon-aware sync** – background checks only while charging on Wi-Fi.
- **Efficiency mode** – dark theme, calmer animations, less background activity.
- **Plant a real tree** – links to independent reforestation charities (no affiliation).
- **Wear OS** – a forest tile for your watch.

**Feel**
- **Themes that change the whole app** (Forest, Eid, Puja, Christmas, Halloween, Ocean, Sakura…):
  backgrounds, cards, bubble shapes, the pattern behind chats, the sky, and gentle effects such as
  snow, lanterns or petals (off in Efficiency mode, or with one switch).
- **Sticker packs** drawn only for amend (starting with *Mendy's Christmas*), bought once through
  Google Play and kept forever. Friends see the stickers you send whether or not they own the pack.
  The drawings are made by code in `tools/stickers/`.
- Living sky that follows the real time of day (sunrise, sun/moon arc, stars, clouds) and
  the local weather.
- Procedural trees that sway, grow with spring physics and shake when tapped.
- Particle bursts (leaves, petals, sparks) on send, reactions and achievements.
- Haptic feedback everywhere; bouncy buttons; animated tabs and transitions.
- A "mycelium" view of the relay network with data packets flowing to each relay.

## Download

**amend is available on Google Play:** https://play.google.com/store/apps/details?id=app.amend.messenger

For developers, every push to `main` also builds APKs with GitHub Actions:
**Actions → Build amend → amend-apk**. `amend-debug.apk` is a test build (installs beside the
real app as `app.amend.messenger.debug`). `amend-release.apk` is only there when the release
key is configured (repository secrets `AMEND_RELEASE_KEYSTORE_B64`, `AMEND_RELEASE_STORE_PASSWORD`,
`AMEND_RELEASE_KEY_ALIAS`, `AMEND_RELEASE_KEY_PASSWORD`).

Pushing a tag like `v2.0.0` attaches the APKs to a GitHub release.

## Build locally

Requires Android Studio (or JDK 17 + Android SDK 35). The project also contains the Wear OS app
(`wear/`).

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest            # crypto test vectors, Signal Protocol sessions, eco rules
./gradlew :app:testDebugUnitTest --tests "app.amend.messenger.LiveRelayTest" -Damend.liveRelays=true
```

## How it's built

| Layer | Where | Notes |
|---|---|---|
| Crypto | `core/crypto` | secp256k1 + BIP-340 Schnorr, ChaCha20, NIP-44 v2, bech32. Native libsecp256k1 on device, pure-Kotlin fallback. Tested against the official NIP-44 vectors and libsecp256k1. |
| Protocol | `core/nostr` | Events (NIP-01), gift wraps (NIP-59), private DMs (NIP-17), relay auth (NIP-42), expiration (NIP-40). |
| Full protection | `core/ratchet` | Signal Protocol (libsignal) inside NIP-17: prekey bundles on Nostr, sessions for every phone, mailboxes. |
| Network | `net` | OkHttp WebSocket relay pool with reconnect, auth, byte counting; optional Tor (built-in tor-android or Orbot), failing closed. |
| Data | `data` | Repository, sealed JSON storage, Keystore-encrypted identity. |
| Eco | `eco` | Forest growth, gardens, challenges, footprint estimates. |
| Calls, SOS, mesh, Tor… | `util` | WebRTC calls, SOS, offline mesh (Nearby), steps, weather, built-in Tor, crash details. |
| UI | `ui` | Jetpack Compose, Material 3, custom Canvas graphics, 15 languages (`assets/i18n`). |

Other folders: `wear/` (Wear OS app), `turn-worker/` (Cloudflare Worker that gives calls
short-lived TURN credentials), `site/` (website files), `docs/` (design and security docs).
amend Web, the browser version, is being built on the `web` branch ([docs/WEB.md](https://github.com/lordbfa/Amend-Mobile/blob/web/docs/WEB.md)).

See [docs/DECENTRALIZATION.md](docs/DECENTRALIZATION.md) for how the network works and how
to make it even more independent (in Bangla).

## Security notes

- **Report a security problem privately:** see [SECURITY.md](SECURITY.md).
- **What amend protects and what it can't hide:** see the [threat model](docs/THREAT_MODEL.md).
  In short: messages, calls and media are end-to-end encrypted and relays can't see who sent a
  message. Chats where both sides have Full protection are forward-secret, and their gift
  wraps go to private mailboxes. Relays still see your IP address unless you use Tor, and
  chats with other Nostr apps use your long-term key.
- amend hasn't had an independent security audit yet. We welcome one and will publish the
  results.
- Optional protections in the app: screen lock, screenshot protection, hidden notification
  content, relay-only calls that hide your IP address, Tor (built in since 4.9.0, or through
  Orbot), and security codes to verify contacts.
- Release builds keep nothing in the system log. If amend ever closes because of an error, it
  keeps the technical details (no messages or keys) on the phone and offers to share them the
  next time it opens; nothing is sent by itself.
- Every build shows the source commit it came from (Settings → App info). Tagged releases come
  with `SHA256SUMS.txt` and a signed build provenance attestation.
- `app/amend-dev.keystore` is public in this repo, so it only signs debug builds
  (`app.amend.messenger.debug`). Release builds are signed only with a private key supplied
  from outside the repository (CI secrets, or `amend.release.*` in `~/.gradle/gradle.properties`);
  without it they are unsigned.

## Licences

- amend source code: GPL-3.0 (see `LICENSE`).
- Poppins font: SIL Open Font License 1.1 (`licenses/Poppins-OFL-1.1.txt`).
- `app/src/test/resources/nip44.vectors.json`: official NIP-44 test vectors (public domain).
- libsignal (Signal Protocol): AGPL-3.0, which combines with amend's GPL-3.0.
- tor-android and jtorctl (Guardian Project): BSD-3-Clause.
- Also uses OkHttp, ZXing, ACINQ secp256k1-kmp, WebRTC (Stream), osmdroid, Google ML Kit and
  Nearby, and AndroidX libraries under their own licences.
