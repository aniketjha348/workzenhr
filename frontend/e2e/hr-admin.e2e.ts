import { expect, test } from "@playwright/test";
import { installBackend } from "./fixtures";

// HR admin journeys (#45): shell/navigation, create employee wizard,
// attendance board, leave requests and payroll runs.
test.describe("HR admin workspace", () => {
  test("dashboard shows live KPIs and sidebar navigation routes between modules", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/dashboard");

    await expect(page.getByRole("heading", { name: /Dashboard/i }).first()).toBeVisible();
    await expect(page.getByText("Present today").first()).toBeVisible();
    await expect(page.getByText("Headcount").first()).toBeVisible();
    await expect(page.getByText("active employees").first()).toBeVisible();

    const sidebar = page.getByRole("navigation").first();
    await sidebar.getByRole("link", { name: "Employees" }).click();
    await page.waitForURL(/\/app\/employees/);
    await expect(page.getByRole("heading", { name: "Employees" }).first()).toBeVisible();
    await expect(page.getByText("Priya Verma")).toBeVisible();
  });

  test("create employee wizard validates per step and submits the payload", async ({ page }) => {
    const backend = await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/employees?action=new");

    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole("navigation", { name: "Form steps" })).toBeVisible();

    // Step 1 requires first and last name.
    await dialog.getByRole("button", { name: "Next" }).click();
    await expect(dialog.getByText(/First name is required/i)).toBeVisible();
    await page.locator("#emp-first-name").fill("Rahul");
    await page.locator("#emp-last-name").fill("Iyer");
    await page.locator("#emp-email").fill("rahul@acme.test");
    await dialog.getByRole("button", { name: "Next" }).click();

    // Step 2 requires the joining date.
    await dialog.getByRole("button", { name: "Next" }).click();
    await expect(dialog.getByText(/Joining date is required/i)).toBeVisible();
    await page.locator("#emp-joining-date").fill("2026-12-01");
    await dialog.getByRole("button", { name: "Next" }).click();

    // Step 3: final submit.
    await dialog.getByRole("button", { name: "Create employee" }).click();
    await expect(dialog).toBeHidden();
    const create = backend.lastCall("POST", "/api/v1/tenant/employees");
    expect(create?.body).toMatchObject({ firstName: "Rahul", lastName: "Iyer", email: "rahul@acme.test", joiningDate: "2026-12-01" });
  });

  test("attendance and payroll modules load their primary surfaces", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/attendance");
    await expect(page.getByRole("heading", { name: "Attendance" }).first()).toBeVisible();
    // HR lands on the live Today board with attendance tabs.
    await expect(page.getByRole("tab", { name: "Today" })).toBeVisible();
    await expect(page.getByRole("tab", { name: "Work from home" })).toBeVisible();

    await page.getByRole("tab", { name: "Work from home" }).click();
    await page.waitForURL(/tab=wfh/);
    await expect(page.getByRole("button", { name: /Request WFH/ })).toBeVisible();

    await page.goto("/app/payroll");
    await expect(page.getByRole("heading", { name: "Payroll" }).first()).toBeVisible();
    await expect(page.getByText(/Pay runs|Salary|Payslips/i).first()).toBeVisible();
  });

  test("leave page shows requests and opens the apply dialog from a deep link", async ({ page }) => {
    await installBackend(page, { role: "hr", preAuthenticated: true });
    await page.goto("/app/leave?action=new");
    await expect(page.getByRole("heading", { name: "Leave" }).first()).toBeVisible();
    await expect(page.getByRole("dialog")).toBeVisible();
    await expect(page.getByRole("dialog").getByText(/Apply|Leave request|Request leave/i).first()).toBeVisible();
  });
});
