import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';

export default defineConfig({
  plugins: [preact()],
  build: {
    target: 'es2022',
    // one origin, no third-party scripts: everything amend Web runs is in this build
    assetsInlineLimit: 0,
    sourcemap: false,
  },
  test: {
    environment: 'node',
  },
});
