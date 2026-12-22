import { expect, test } from "@playwright/test";
import { installBackend, TENANT_SESSIONS, type Backend } from "./fixtures";

const TENANT_ORIGIN = (process.env.E2E_BASE_URL ?? "http://127.0.0.1:3100").replace("127.0.0.1", "acme.localhost");

// Tenant auth journey (#45): login (with MFA step), shell paints, logout and
// session expiry redirect back to the workspace login.
test.describe("tenant authentication", () => {
  test("signs in with the MFA step and reaches the tenant shell", async ({ page }) => {
    const backend = await installBackend(page, { role: "hr", requireMfa: true });
    await page.goto(`${TENANT_ORIGIN}/login`);

    await expect(page.getByRole("heading", { name: "Sign in to your workspace" })).toBeVisible();
    await page.getByLabel("Work email").fill("aarav@acme.test");
    await page.locator('input[autocomplete="current-password"]').fill("CorrectHorse#1");
    await page.getByRole("button", { name: "Sign in" }).click();

    // MFA_REQUIRED swaps the submit label and reveals the TOTP field with focus.
    const totp = page.getByLabel("Authenticator code");
    await expect(totp).toBeVisible();
    await expect(totp).toBeFocused();
    await expect(page.getByRole("button", { name: "Verify & sign in" })).toBeVisible();
    await totp.fill("123456");
    await page.getByRole("button", { name: "Verify & sign in" }).click();

    await page.waitForURL(/\/dashboard/, { timeout: 20_000 });
    await expect(page.getByRole("navigation", { name: "Workspace navigation" })).toBeVisible();
    const loginCalls = backend.calls.filter((c) => c.method === "POST" && c.url === "/api/v1/auth/login");
    expect(loginCalls).toHaveLength(2);
    expect(loginCalls[1].body).toMatchObject({ email: "aarav@acme.test", totpCode: "123456" });
  });

  test("unverified owner must verify email before workspace data loads", async ({ page }) => {
    type SessionFixture = {
      userType: "tenant";
      tenant: {
        user: { email: string; emailVerified?: boolean; emailVerificationDelivered?: boolean };
        [key: string]: unknown;
      };
      platform: null;
    };
    const unverified = JSON.parse(JSON.stringify(TENANT_SESSIONS.hr)) as SessionFixture;
    unverified.tenant.user.email = "owner@acme.test";
    unverified.tenant.user.emailVerified = false;
    // A verification mail was delivered, so the workspace gate applies.
    unverified.tenant.user.emailVerificationDelivered = true;
    const verified = JSON.parse(JSON.stringify(unverified)) as SessionFixture;
    verified.tenant.user.emailVerified = true;

    let backend!: Backend;
    backend = await installBackend(page, {
      preAuthenticated: true,
      overrides: {
        "/api/v1/auth/resend-verification": () => ({
          verified: false, email: "owner@acme.test", token: null, emailSent: true,
        }),
        "/api/v1/auth/verify-email": () => {
          backend.setMe(verified);
          return { verified: true, email: "owner@acme.test", token: null, emailSent: false };
        },
      },
    });
    backend.setMe(unverified);

    await page.goto(`${TENANT_ORIGIN}/app/dashboard`);
    await expect(page.getByRole("heading", { name: "Verify your email to unlock your workspace" })).toBeVisible();
    expect(backend.calls.filter((call) => call.url === "/api/v1/tenant/overview")).toHaveLength(0);

    await page.getByRole("button", { name: "Resend verification email" }).click();
    await expect(page.getByRole("heading", { name: "Verification email sent" })).toBeVisible();

    await page.goto(`${TENANT_ORIGIN}/verify-email?token=browser-test-token`);
    await page.waitForURL(/\/dashboard/, { timeout: 20_000 });
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();

    expect(backend.calls.some((call) => call.url === "/api/v1/auth/resend-verification")).toBe(true);
    expect(backend.calls.some((call) => call.url === "/api/v1/auth/verify-email")).toBe(true);
    expect(backend.calls.some((call) => call.url === "/api/v1/tenant/overview")).toBe(true);
  });

  test("unverified owner without a delivered mail keeps the workspace usable", async ({ page }) => {
    type SessionFixture = {
      userType: "tenant";
      tenant: {
        user: { email: string; emailVerified?: boolean; emailVerificationDelivered?: boolean };
        [key: string]: unknown;
      };
      platform: null;
    };
    const unverified = JSON.parse(JSON.stringify(TENANT_SESSIONS.hr)) as SessionFixture;
    unverified.tenant.user.email = "owner@acme.test";
    unverified.tenant.user.emailVerified = false;
    // No verification mail ever reached the transport: never gate the workspace.
    unverified.tenant.user.emailVerificationDelivered = false;

    const backend = await installBackend(page, { preAuthenticated: true });
    backend.setMe(unverified);

    await page.goto(`${TENANT_ORIGIN}/app/dashboard`);
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();
    await expect(
      page.getByRole("status").filter({ hasText: "Your email isn't verified yet" }),
    ).toBeVisible();
    // Not gated: no redirect to the verify page and tenant data loads normally.
    // The SPA normalizes /app/dashboard to /dashboard, so match the surface.
    const pathname = new URL(page.url()).pathname;
    expect(pathname).not.toContain("verify-email");
    expect(pathname).toMatch(/dashboard$/);
    expect(backend.calls.some((call) => call.url === "/api/v1/tenant/overview")).toBe(true);
  });

  test("rejected credentials keep the user on the login form with an error", async ({ page }) => {
    await installBackend(page, { role: "hr" });
    await page.route("**/api/v1/auth/login", (route) =>
      route.fulfill({
        status: 401,
        contentType: "application/json",
        body: JSON.stringify({ success: false, data: null, error: "Invalid email or password.", errorCode: "INVALID_CREDENTIALS" }),
      })
    );
    await page.goto(`${TENANT_ORIGIN}/login`);
    await page.getByLabel("Work email").fill("aarav@acme.test");
    await page.locator('input[autocomplete="current-password"]').fill("wrong-password");
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.getByRole("alert").filter({ hasText: /Email or password is incorrect/i })).toBeVisible();
    expect(new URL(page.url()).pathname).toBe("/login");
  });

  test("session expiry signs the user out and returns to login with a reason", async ({ page }) => {
    const backend = await installBackend(page, {
      role: "hr",
      preAuthenticated: true,
    });
    await page.goto(`${TENANT_ORIGIN}/app/dashboard`);
    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();

    backend.expireSession();
    // A data request now answers 401 and triggers the global expiry handler.
    await page.getByRole("navigation", { name: "Workspace navigation" }).getByRole("link", { name: "Employees" }).click();
    await page.waitForURL(/\/login\?.*reason=expired/, { timeout: 20_000 });
    await expect(page.getByText(/Your session expired/i)).toBeVisible();
  });

  test("forgot-password route is reachable and announces email instructions", async ({ page }) => {
    await installBackend(page, { role: "hr" });
    await page.route("**/api/v1/auth/forgot-password", (route) =>
      route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({ success: true, data: { ok: true }, error: null, errorCode: null }),
      })
    );
    await page.goto(`${TENANT_ORIGIN}/forgot-password`);
    await expect(page.getByRole("heading", { name: /Forgot|Reset/i }).first()).toBeVisible();
    await page.getByLabel(/Work email|Email/i).fill("aarav@acme.test");
    await page.getByRole("button", { name: /Send|Reset/i }).first().click();
    await expect(page.getByText(/link|reset/i).first()).toBeVisible();
  });
});
