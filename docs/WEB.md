# amend Web

amend in the browser, at **web.getamend.app**. Source: [`web/`](../web).

## What it is

A linked device of your account, like a second phone. On the phone: **You → Link another
phone**; in the browser: scan that code with the camera (or paste it), then choose a password.
From then on the browser gets its own Signal Protocol keys and receives new messages, fully
protected, alongside your phone.

Phase 1 (now): one-to-one chats with Full protection and mailboxes, message requests, read
receipts, replies, edits, unsend, reactions, disappearing messages,
security codes, and unlinking. SOS alerts from friends appear in the chat with a map link.
The same safety rules as the app: amend's moderation list, and the stranger shield for people
under 18 (asked when linking; the answer stays in the browser).

Next: the same look as the app and the website, and everything eco except walking (planting and
growing trees, the forest, points, achievements, challenges, the eco map, Grove, animal welfare);
then shared gardens, photos and files, stories and Instants, calls.

Not possible in a browser: built-in Tor (use Tor Browser or Orbot's VPN mode instead), sending
SOS with background location, the offline mesh, the watch app, step counting, screenshot
protection, and notifications while amend Web is closed (that would need a push server, which
amend doesn't run).

## Security model, honestly

| | Phone | amend Web |
|---|---|---|
| Where your secret key (nsec) and protection keys are kept | Android Keystore (hardware-backed) | IndexedDB in this browser, encrypted with your password (PBKDF2-SHA256, 600,000 rounds → AES-256-GCM, non-extractable key, each record bound to its name) |
| When they are readable | while the phone is unlocked | while amend Web is open and unlocked; "Lock now" or closing the tab forgets the key |
| Where the app's code comes from | installed once, signed | served again by web.getamend.app on every visit |

What that means:

- **Use amend Web only on a computer you trust.** Malware on the computer, or someone who knows
  the password and uses that browser profile, can read your chats there.
- **The web server is part of the trust.** Someone who took over web.getamend.app could serve
  code that steals the keys of people who open it afterwards. To limit that: the site is static
  (no server code), loads nothing from anywhere else, and sends a strict Content Security
  Policy (`web/app/public/_headers`). Every build's file checksums are printed in CI
  (`dist-SHA256SUMS.txt`), so the files served can be compared with the source.
- **One tab at a time.** Two tabs writing the same Signal Protocol state would lose messages,
  so a second tab refuses to open.
- **No history.** A newly linked browser can't open messages sent before it was linked; that
  is forward secrecy working.
- **Forgetting the password** can't be undone: remove amend Web from the browser and link again.
- **Unlinking** publishes a "retired" bundle signed with your protection identity, so contacts
  stop sending to the browser, then deletes everything amend Web kept there.
- Profile photos from other websites are not loaded (the page only talks to its own origin and
  to relays), so image hosts never see your IP address.

## How it is checked

- `web/interop` (CI): libsignal compiled to WebAssembly against the JVM libsignal the Android
  app uses, in both directions (29 checks), and amend Web's TypeScript against the Android app's
  own Kotlin protocol code — `Ratchet.kt`, `RatchetStore.kt`, `GiftWrap.kt`, `Event.kt`,
  `SafetyCode.kt` — through gift wraps and mailboxes (27 checks).
- `web/app/test`: unit tests of the TypeScript core with the real WebAssembly.

## Licence

amend Web is AGPL-3.0, because it is served over the network and includes libsignal (AGPL-3.0).
