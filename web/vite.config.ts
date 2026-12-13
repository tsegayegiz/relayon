import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// In development the dashboard talks to a server on :8080. In production the server serves these files.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
      '/v1': 'http://localhost:8080',
    },
  },
  build: { outDir: 'dist', sourcemap: false },
});
