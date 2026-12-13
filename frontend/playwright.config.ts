import { defineConfig, devices } from '@playwright/test'

// End-to-end tests: a real browser against the real backend (dev profile) and MongoDB.
// The database must already run: `make run-db-dev` in the repo root.
// Backend and Vite are started here unless they already run (e.g. via `make run-dev`).
// E2E_FRESH_SERVERS=1 (set by `make release-check`) always starts them from the checked-out code
// and fails if ports 8080/8081 are taken, so a stale dev server is never what gets tested.
const reuseExistingServer = !process.env.E2E_FRESH_SERVERS

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: 'http://localhost:8081',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: [
    {
      command: './mvnw spring-boot:run -Dspring-boot.run.profiles=dev',
      cwd: '../backend',
      // Public endpoint: answers once the Spring context is up.
      url: 'http://localhost:8080/api/v1/recipe/all',
      reuseExistingServer,
      timeout: 180_000,
    },
    {
      command: 'npm run dev',
      url: 'http://localhost:8081',
      reuseExistingServer,
      timeout: 60_000,
    },
  ],
})
