import { defineConfig, devices } from "@playwright/test";

// Browser-level E2E + visual regression (#45).
//
// Runs against the production standalone build served by
// scripts/e2e-server.mjs, with deterministic API fixtures installed per test
// (see e2e/fixtures.ts). No database or backend is required.
const PORT = Number(process.env.E2E_PORT ?? 3100);
const BASE_URL = process.env.E2E_BASE_URL ?? `http://127.0.0.1:${PORT}`;

export default defineConfig({
  testDir: "./e2e",
  testMatch: "**/*.e2e.ts",
  outputDir: "test-results",
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  // CI does build/test/lint; visual judgement is a human job. Screenshot
  // comparisons become no-ops in CI while every functional assertion still runs.
  ignoreSnapshots: !!process.env.CI,
  // Keep visual snapshots stable: one worker, frozen time and reduced motion.
  workers: process.env.CI ? 1 : undefined,
  timeout: 45_000,
  expect: {
    timeout: 10_000,
    toHaveScreenshot: {
      animations: "disabled",
      maxDiffPixelRatio: 0.01,
      threshold: 0.2,
    },
  },
  reporter: [
    ["list"],
    ["html", { outputFolder: "playwright-report", open: "never" }],
  ],
  use: {
    baseURL: BASE_URL,
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "off",
    locale: "en-IN",
    timezoneId: "Asia/Kolkata",
    colorScheme: "light",
    reducedMotion: "reduce",
    launchOptions: {
      args: [
        "--host-resolver-rules=MAP acme.localhost 127.0.0.1, MAP platform.localhost 127.0.0.1, MAP beta-labs.localhost 127.0.0.1",
      ],
    },
  },
  projects: [
    {
      name: "desktop-chromium",
      testIgnore: ["**/mobile.e2e.ts"],
      use: {
        ...devices["Desktop Chrome"],
        viewport: { width: 1440, height: 900 },
      },
    },
    {
      name: "mobile-chromium",
      testMatch: ["**/mobile.e2e.ts"],
      use: {
        ...devices["Pixel 7"],
        viewport: { width: 390, height: 844 },
      },
    },
  ],
  webServer: {
    command: "node scripts/e2e-server.mjs",
    url: `${BASE_URL}/robots.txt`,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
    env: {
      PORT: String(PORT),
      HOSTNAME: "127.0.0.1",
      NODE_ENV: "production",
    },
  },
});
