import { expect, test } from "@playwright/test";
import { installBackend } from "./fixtures";

// Employee ESS and manager approval journey (#45): quick actions, leave
// request dialog, work-from-home request and approving from the unified Inbox.
test.describe("employee ESS and manager approvals", () => {
  test("employee uses quick actions and submits a leave request", async ({ page }) => {
    const backend = await installBackend(page, { role: "employee", preAuthenticated: true });
    await page.goto("/app/ess");

    await expect(page.getByText("My workspace").or(page.getByText("Good morning")).first()).toBeVisible();
    await expect(page.getByText("Quick actions")).toBeVisible();
    await expect(page.getByRole("link", { name: /Apply leave/i })).toBeVisible();
    await expect(page.getByRole("link", { name: /Request WFH/i })).toBeVisible();

    await page.getByRole("link", { name: /Apply leave/i }).click();
    await page.waitForURL(/\/app\/leave\?action=new/);
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole("button", { name: /Apply|Submit|Save/i }).last()).toBeVisible();
    // The dialog is backed by the leave types endpoint (mocked empty rows here
    // are still fetched — proves the module data layer wired the query).
    await expect.poll(() => backend.calls.some((c) => c.url.includes("/api/v1/tenant/leave/types"))).toBe(true);
  });

  test("employee requests work from home and sees it in the WFH tab", async ({ page }) => {
    const backend = await installBackend(page, { role: "employee", preAuthenticated: true });
    await page.goto("/app/ess");
    await page.getByRole("link", { name: /Request WFH/i }).click();
    await page.waitForURL(/\/app\/attendance\?tab=wfh&action=new/);

    const dialog = page.getByRole("dialog");
    await expect(dialog.getByText("Request work from home")).toBeVisible();
    await page.locator("#wfh-reason").fill("Home internet installation");
    await dialog.getByRole("button", { name: "Save" }).click();

    await expect(dialog).toBeHidden();
    const create = backend.lastCall("POST", "/api/v1/tenant/attendance/wfh/requests");
    expect(create?.body).toMatchObject({ halfDay: false, reason: "Home internet installation" });
    await expect(page.getByText(/Home internet installation/)).toBeVisible();
  });

  test("manager reviews leave and WFH requests from the unified Inbox", async ({ page }) => {
    const backend = await installBackend(page, { role: "manager", preAuthenticated: true });
    await page.goto("/app/inbox");

    await expect(page.getByRole("heading", { name: "Inbox" })).toBeVisible();
    await expect(page.getByText("Priya Verma · Casual Leave")).toBeVisible();
    await expect(page.getByText("Priya Verma · Work from home")).toBeVisible();

    // Approve the leave row: confirmation dialog then PATCH leave request.
    const leaveRow = page.getByText("Priya Verma · Casual Leave").locator("xpath=ancestor::div[contains(@class,'justify-between')][1]");
    await leaveRow.getByRole("button", { name: "Approve" }).click();
    const confirm = page.getByRole("alertdialog").or(page.getByRole("dialog"));
    await expect(confirm.getByText("Approve this request?")).toBeVisible();
    await confirm.getByRole("button", { name: "Approve" }).click();
    await expect.poll(() => backend.calls.some((c) => c.method === "PATCH" && c.url === "/api/v1/tenant/leave/requests/lr-1")).toBe(true);

    // Approve the WFH row: PATCH goes to the attendance WFH endpoint.
    const wfhRow = page.getByText("Priya Verma · Work from home").locator("xpath=ancestor::div[contains(@class,'justify-between')][1]");
    await wfhRow.getByRole("button", { name: "Approve" }).click();
    const confirmWfh = page.getByRole("alertdialog").or(page.getByRole("dialog"));
    await confirmWfh.getByRole("button", { name: "Approve" }).click();
    await expect
      .poll(() => backend.calls.some((c) => c.method === "PATCH" && c.url === "/api/v1/tenant/attendance/wfh/requests/w1"))
      .toBe(true);
  });

  test("employee sees only updates in the Inbox and no approvals inbox call", async ({ page }) => {
    const backend = await installBackend(page, { role: "employee", preAuthenticated: true });
    await page.goto("/app/inbox");
    await expect(page.getByRole("heading", { name: "Inbox" })).toBeVisible();
    await expect(page.getByRole("tab", { name: "Updates" })).toBeVisible();
    await expect(page.getByRole("tab", { name: "Needs action" })).toHaveCount(0);
    await expect.poll(() => backend.calls.some((c) => c.url.includes("/approvals/inbox"))).toBe(false);
  });
});
