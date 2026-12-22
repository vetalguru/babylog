import { defineConfig, devices } from "@playwright/test";

// Chromium for desktop and Android browsers, WebKit for the iPad wall panel
// and iPhones. Kyiv time, so "today" and clocks are the family's.
export default defineConfig({
  testDir: ".",
  testMatch: "*.spec.mjs",
  outputDir: "test-results",
  fullyParallel: true,
  forbidOnly: true,
  retries: 0,
  reporter: [["list"]],
  use: {
    baseURL: process.env.BASE_URL ?? "http://127.0.0.1:8080",
    timezoneId: "Europe/Kyiv",
    locale: "en-GB",
  },
  projects: [
    { name: "chromium", use: { browserName: "chromium" } },
    { name: "webkit", use: { browserName: "webkit" } },
  ],
});
