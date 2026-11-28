# amend Web

The browser version of [amend](https://github.com/lordbfa/Amend-Mobile), the private messenger.

Work in progress. First step: libsignal's protocol (PQXDH + Double Ratchet, the same 0.86.5 the
Android app uses) compiled to WebAssembly, and a CI test proving that the browser and the phone
open each other's messages in both directions.

- `signal-wasm/` — libsignal-protocol behind a small JavaScript API (Rust, wasm-bindgen)
- `interop/` — the browser ↔ phone test: JVM libsignal (as on Android) against the WebAssembly build
