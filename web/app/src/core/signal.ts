// Loads libsignal's protocol (compiled to WebAssembly by web/signal-wasm) once.
import init, { initSync, SignalStore } from '../wasm/pkg-web/amend_signal_wasm.js';

export { SignalStore };

let ready: Promise<void> | null = null;

/** In the browser: fetches and starts the WebAssembly module (same origin only). */
export function loadSignal(): Promise<void> {
  ready ??= init().then(() => undefined);
  return ready;
}

/** In tests (Node): starts it from the file's bytes. */
export function loadSignalSync(bytes: Uint8Array): void {
  initSync({ module: bytes });
  ready = Promise.resolve();
}
