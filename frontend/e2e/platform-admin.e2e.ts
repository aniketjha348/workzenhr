import { expect, test } from "@playwright/test";
import { installBackend } from "./fixtures";

const PLATFORM_ORIGIN = (process.env.E2E_BASE_URL ?? "http://127.0.0.1:3100").replace("127.0.0.1", "platform.localhost");

// Platform admin journeys (#45): sign-in, dashboard KPIs, tenants list and
// tenant creation from the operator console.
test.describe("platform administration", () => {
  test("operator signs in, sees dashboards and creates a tenant", async ({ page }) => {
    const backend = await installBackend(page, { role: "platform" });
    await page.goto(`${PLATFORM_ORIGIN}/admin/login`);

    await expect(page.getByRole("heading", { name: /WorkZen HR Platform/i })).toBeVisible();
    await page.locator("#platform-email").fill("ops@workzenhr.in");
    await page.locator("#platform-password").fill("PlatformPass#1");
    await page.getByRole("button", { name: "Sign in" }).click();

    await page.waitForURL(/\/dashboard/, { timeout: 20_000 });
    await expect(page.getByText("Total tenants").or(page.getByText("12")).first()).toBeVisible();

    await page.goto(`${PLATFORM_ORIGIN}/tenants`);
    await expect(page.getByRole("heading", { name: /Tenants|Organizations/i }).first()).toBeVisible();
    await expect(page.getByText("Acme Corp")).toBeVisible();
    await expect(page.getByText("Beta Labs")).toBeVisible();

    const create = page.getByRole("button", { name: "New organization" });
    await create.click();
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    await page.locator("#org-name").fill("Gamma Works");
    await page.locator("#org-slug").fill("gamma-works");
    await page.locator("#owner-name").fill("Riya Shah");
    await page.locator("#owner-email").fill("riya@gamma.test");
    const submit = dialog.getByRole("button", { name: "Create workspace" });
    await expect(submit).toBeEnabled();
    await submit.click();
    await expect.poll(() => backend.lastCall("POST", "/api/v1/platform/tenants")).toBeTruthy();
    expect(backend.lastCall("POST", "/api/v1/platform/tenants")?.body).toMatchObject({
      name: "Gamma Works",
      slug: "gamma-works",
      ownerName: "Riya Shah",
      ownerEmail: "riya@gamma.test",
    });
  });
});
