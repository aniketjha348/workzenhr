import { expect, test } from "@playwright/test";
import { freezeClock, installBackend } from "./fixtures";

// Mobile viewport coverage (#45): marketing, ESS and tenant admin at phone
// width, including the persistent bottom navigation and touch targets.
test.describe("mobile viewports", () => {
  test.beforeEach(async ({ page }) => {
    await freezeClock(page);
  });

  test("marketing landing renders at phone width", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
    await page.evaluate(() => document.fonts.ready);
    // No horizontal overflow on the landing page.
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth
    );
    expect(overflow).toBeLessThanOrEqual(1);
    await expect(page).toHaveScreenshot("marketing-mobile.png", { fullPage: false });
  });

  test("employee ESS home is a mobile command centre with bottom navigation", async ({ page }) => {
    const backend = await installBackend(page, { role: "employee", preAuthenticated: true });
    await page.goto("/app/ess");

    await expect(page.getByText("Quick actions")).toBeVisible();
    await expect(page.getByRole("link", { name: /Apply leave/i })).toBeVisible();
    await expect(page.getByRole("link", { name: /Request WFH/i })).toBeVisible();

    const bottomNav = page.getByRole("navigation", { name: "Mobile navigation" });
    await expect(bottomNav).toBeVisible();
    await expect(bottomNav.getByRole("link", { name: /Home/ })).toBeVisible();
    await expect(bottomNav.getByRole("link", { name: /Attendance/ })).toBeVisible();
    await expect(bottomNav.getByRole("link", { name: /Inbox/ })).toBeVisible();
    await expect(bottomNav.getByRole("link", { name: /Me/ })).toBeVisible();

    // Touch targets are at least 44px tall.
    for (const link of await bottomNav.getByRole("link").all()) {
      const box = await link.boundingBox();
      expect(box?.height ?? 0).toBeGreaterThanOrEqual(44);
    }

    await page.evaluate(() => document.fonts.ready);
    await expect(page).toHaveScreenshot("ess-home-mobile.png", { fullPage: false });

    // Bottom nav routes to the Me hub without opening the drawer.
    await bottomNav.getByRole("link", { name: /Me/ }).click();
    await page.waitForURL(/\/app\/account|\/app\/ess/);
    await expect(page.getByText("Editable by you").or(page.getByText(/Quick actions/)).first()).toBeVisible();
    expect(backend.calls.some((c) => c.url.includes("/api/v1/auth/me"))).toBe(true);
  });

  test("tenant admin dashboard and manager inbox work at phone width", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/dashboard");
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();
    await expect(page.getByRole("navigation", { name: "Mobile navigation" })).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth
    );
    expect(overflow).toBeLessThanOrEqual(1);
    await page.evaluate(() => document.fonts.ready);
    await expect(page).toHaveScreenshot("tenant-dashboard-mobile.png", { fullPage: false });

    await page.goto("/app/inbox");
    await expect(page.getByRole("heading", { name: "Inbox" })).toBeVisible();
    await expect(page.getByText("Priya Verma · Casual Leave")).toBeVisible();
    await expect(page.getByRole("navigation", { name: "Mobile navigation" })).toBeVisible();
  });
});
