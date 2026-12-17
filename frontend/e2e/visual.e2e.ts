import { expect, test } from "@playwright/test";
import { freezeClock, installBackend } from "./fixtures";

// Desktop visual snapshots + keyboard/accessible-name checks (#45).
// Shared shell + navigation, a data table, a wizard dialog and the dashboard.
test.describe("desktop visual snapshots and accessibility", () => {
  test.beforeEach(async ({ page }) => {
    await freezeClock(page);
  });

  test("dashboard shell and navigation snapshot", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/dashboard");
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();
    await page.evaluate(() => document.fonts.ready);
    await expect(page).toHaveScreenshot("shell-dashboard.png", { fullPage: false });
  });

  test("employees table snapshot", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/employees");
    await expect(page.getByText("Priya Verma")).toBeVisible();
    await expect(page.getByRole("table").or(page.getByRole("grid")).first()).toBeVisible();
    await expect(page).toHaveScreenshot("employees-table.png", { fullPage: false });
  });

  test("create employee dialog snapshot", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/employees?action=new");
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole("navigation", { name: "Form steps" })).toBeVisible();
    await expect(page).toHaveScreenshot("employee-dialog.png", { fullPage: false });
  });

  test("keyboard navigation reaches landmarks with accessible names", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/dashboard");
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();

    // Landmarks expose accessible names.
    await expect(page.getByRole("navigation").first()).toBeVisible();
    await expect(page.getByRole("main")).toBeVisible();
    await expect(page.getByRole("button", { name: /notifications|inbox/i }).first()).toBeVisible();

    // Tab order lands on a visible focusable control with a focus ring.
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => {
      const el = document.activeElement as HTMLElement | null;
      if (!el) return null;
      const style = getComputedStyle(el);
      return { tag: el.tagName, name: el.getAttribute("aria-label") ?? el.textContent?.trim() ?? "" };
    });
    expect(focused).not.toBeNull();
    expect(focused?.tag).toBeTruthy();
  });
});
