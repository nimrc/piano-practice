import { existsSync } from 'node:fs';
import { defineConfig } from 'vite';

// `npm start` opens the page; on a Mac prefer Chrome, since Safari has no Web MIDI.
if (process.platform === 'darwin' && !process.env.BROWSER && existsSync('/Applications/Google Chrome.app')) {
  process.env.BROWSER = 'google chrome';
}

// Web MIDI needs a secure context; localhost counts as one.
export default defineConfig({
  base: './',
  server: { host: 'localhost', port: 5179, strictPort: true },
  preview: { host: 'localhost', port: 5179, strictPort: true },
  // VexFlow's Bravura font is embedded in the bundle.
  build: { target: 'es2022', chunkSizeWarningLimit: 2000 },
});
