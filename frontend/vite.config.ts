/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

/**
 * Vite configuration (https://vite.dev/config/).
 *
 * In development the browser talks only to Vite (port 5173). Requests to /api are forwarded to the
 * Spring Boot backend on port 8080, so the UI and the API share one origin: no CORS setup is
 * needed, and the server-sent price stream passes through unchanged.
 */
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.BACKEND_URL ?? 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
})
