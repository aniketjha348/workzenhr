import { expect, test } from "@playwright/test";
import { installBackend } from "./fixtures";

// Marketing journey (#45): landing → pricing → signup → workspace creation.
test.describe("marketing → pricing → signup → workspace", () => {
  test("visitor can move from the landing page to pricing and start a workspace", async ({ page }) => {
    const backend = await installBackend(page, { role: "hr" });

    await page.goto("/");
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
    await expect(page.getByRole("link", { name: /Pricing/i }).first()).toBeVisible();

    await page.goto("/pricing");
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
    const startFree = page.getByRole("link", { name: /Start free|Get started/i }).first();
    await expect(startFree).toBeVisible();

    await page.goto("/signup");
    await expect(page.getByRole("heading", { name: "Create your WorkZen HR workspace" })).toBeVisible();

    // Step 0 (Workspace): organization name auto-suggests a slug, live check passes.
    // The old plan step is gone (#107): self-serve signup provisions the free
    // Starter plan and plan choice lives in Billing.
    await page.getByLabel("Organization name").fill("Acme Labs");
    const slugInput = page.getByLabel("Workspace address");
    await expect(slugInput).toHaveValue("acme-labs");
    await expect(page.getByText(/Available at acme-labs/i)).toBeVisible();
    await page.getByRole("button", { name: "Continue" }).click();

    // Step 1 (Team size): informational estimate, defaults to one employee.
    await expect(page.getByLabel("Employees")).toHaveValue("1");
    await page.getByRole("button", { name: "Continue" }).click();

    // Step 2 (Your account): fill the owner account and provision the tenant.
    await page.getByLabel("Full name").fill("Aarav Sharma");
    await page.getByLabel(/Work email/i).fill("aarav@acmelabs.test");
    const passwordInputs = page.locator('input[autocomplete="new-password"]');
    await passwordInputs.nth(0).fill("AcmeLabs#2026");
    await passwordInputs.nth(1).fill("AcmeLabs#2026");
    // The tenant host is local-only in this test. Intercept its login page
    // so CI does not depend on wildcard *.localhost DNS / IPv4-vs-IPv6 binding.
    await page.route("**/login", async (route) => {
      const target = new URL(route.request().url());
      if (target.hostname === "acme-labs.localhost") {
        await route.fulfill({
          status: 200,
          contentType: "text/html",
          body: "<!doctype html><html><head><title>Acme Labs login</title></head><body>Local tenant login fixture</body></html>",
        });
        return;
      }
      await route.continue();
    });
    await page.getByRole("button", { name: "Create workspace" }).click();

    // Canonical onboarding: the new workspace lands on its own subdomain login.
    await page.waitForURL(/acme-labs\.localhost:\d+\/login/, { timeout: 20_000 });
    const signupCall = backend.lastCall("POST", "/api/v1/auth/signup");
    expect(signupCall?.body).toMatchObject({
      orgName: "Acme Labs",
      slug: "acme-labs",
      email: "aarav@acmelabs.test",
      planKey: "starter",
    });
  });

  test("public entity pages are reachable with structured data", async ({ page }) => {
    await page.goto("/about");
    await expect(page.getByRole("heading", { name: "About WorkZen HR" })).toBeVisible();
    await page.goto("/contact");
    await expect(page.getByRole("heading", { name: "Contact WorkZen HR" })).toBeVisible();
    await expect(page.getByRole("link", { name: "support@workzenhr.in" }).first()).toBeVisible();
    await page.goto("/evidence");
    await expect(page.getByRole("heading", { name: "WorkZen HR product evidence" })).toBeVisible();
  });
});
