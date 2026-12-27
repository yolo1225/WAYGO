import { defineConfig } from '@playwright/test'
import { fileURLToPath } from 'node:url'

const port = Number(process.env.WAYGO_VERIFY_PORT || 41739)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw new Error('Invalid WAYGO_VERIFY_PORT')
const baseURL = `http://127.0.0.1:${port}`

export default defineConfig({
  testMatch: ['journeys.spec.mjs', 'issue1.spec.mjs', 'issue2.spec.mjs', 'issue3.spec.mjs', 'issue4.spec.mjs', 'issue5.spec.mjs', 'issue6.spec.mjs', 'issue12.spec.mjs', 'issue13.spec.mjs', 'issue14.spec.mjs', 'issue15.spec.mjs', 'issue16.spec.mjs', 'issue17.spec.mjs', 'issue18.spec.mjs', 'design.spec.mjs'],
  outputDir: process.env.WAYGO_VERIFY_OUTPUT || 'test-results',
  workers: 1,
  use: {
    baseURL,
    channel: 'msedge',
    viewport: { width: 390, height: 844 },
    trace: 'on',
    screenshot: 'only-on-failure',
  },
  webServer: {
    command: `npm run dev -- --host 127.0.0.1 --port ${port} --strictPort`,
    cwd: fileURLToPath(new URL('../../../frontend/', import.meta.url)),
    port,
    reuseExistingServer: false,
  },
})
