import { defineConfig } from 'vite';

// Served from the APK by WebViewAssetLoader at https://appassets.androidplatform.net/assets/hands/.
export default defineConfig({
  base: './',
  publicDir: 'vendor/mechanical-pianist/public',
  build: {
    target: 'es2022',
    outDir: '../../app/src/main/assets/hands',
    emptyOutDir: true,
    assetsDir: 'js',
    chunkSizeWarningLimit: 2500,
  },
  // The vendored planner reads it; this embed keys its own cache instead.
  define: { __PLAN_VERSION__: JSON.stringify('piano-practice') },
  worker: { format: 'es' },
});
