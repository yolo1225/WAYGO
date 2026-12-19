import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: process.env.WAYGO_API_TARGET ?? 'http://localhost:8080' },
      '/ws': { target: process.env.WAYGO_API_TARGET ?? 'http://localhost:8080', ws: true },
    },
  },
})
