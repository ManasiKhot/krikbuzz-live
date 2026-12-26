import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173, strictPort: true,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080' },
      '/ws': { target: 'ws://127.0.0.1:8080', ws: true }
    }
  },
  // This folder contains only the generated client. Spring Boot serves it at /.
  build: {
    outDir: '../backend/src/main/resources/static', emptyOutDir: true,
    rollupOptions: { output: { entryFileNames: 'app.js', assetFileNames: '[name][extname]' } }
  }
})
