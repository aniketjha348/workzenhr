import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, path), "utf8")

describe("wave 2 audit fixes", () => {
  test("workspace finder reads workspaceName/workspaceStatus instead of treating error as failure", () => {
    const finder = read("apps/web/src/components/hrms/landing/workspace-finder.tsx")
    expect(finder).toContain("res.workspaceName")
    expect(finder).toContain('res.workspaceStatus === "SUSPENDED"')
    expect(finder).not.toContain("if (res.error) {")
  })

  test("platform monitoring requests the detailed health payload", () => {
    const admin = read("apps/web/src/components/hrms/platform-admin.tsx")
    expect(admin).toContain("/api/v1/platform/health?detail=1")
  })

  test("ATS kanban can reach every stage", () => {
    const recruitment = read("apps/web/src/components/hrms/tenant-recruitment.tsx")
    expect(recruitment).not.toContain("STAGES.filter((s) => s !== stage).slice(0, 2)")
    expect(recruitment).toContain("STAGES.filter((s) => s !== stage).map")
    expect(recruitment).toContain("Move to…")
  })

  test("payroll run dialog renders header/loading/error independent of fetched data", () => {
    const dialog = read("apps/web/src/components/hrms/tenant-payroll/run-dialog.tsx")
    expect(dialog).not.toContain("{run && data && (")
    expect(dialog).toContain("ErrorState message={error} onRetry={refresh}")
    expect(dialog).toContain("loading || !data ? (")
  })

  test("mobile payslips use the real API fields", () => {
    const screen = read("apps/mobile/src/screens/PayslipsScreen.tsx")
    expect(screen).not.toContain("grossSalary")
    expect(screen).not.toContain("epfEmployee")
    expect(screen).toContain("p.deductions")
    expect(screen).toContain("p.totalDeductions")
    const client = read("apps/mobile/src/lib/api.ts")
    expect(client).toContain("deductions: string; taxBreakup: string")
  })

  test("tenant delete uses the DELETE route, not the lifecycle actions route", () => {
    const detail = read("apps/web/src/components/hrms/platform-tenants/tenant-detail.tsx")
    expect(detail).toContain('mutate<{ message?: string }>(`/api/v1/platform/tenants/${id}`, "DELETE")')
    expect(detail).toContain('confirm.action === "delete"')
  })

  test("leave form is only cleared after the server accepts the request", () => {
    const leave = read("apps/web/src/components/hrms/tenant-leave.tsx")
    expect(leave).toContain("const ok = await onApply(")
    expect(leave).toContain("if (ok) setForm(")
    expect(leave).toContain('setFormError("The end date cannot be before the start date.")')
  })

  test("mobile production requests target the tenant subdomain", () => {
    const client = read("apps/mobile/src/lib/api.ts")
    expect(client).toContain("function workspaceOrigin(")
    expect(client).toContain("https://${workspace.toLowerCase().trim()}.${root}")
    expect(client).toContain("const explicitHost = explicit.replace")
    expect(client).toContain("const origin = (currentWorkspace ? workspaceOrigin(currentWorkspace) : null) || API_BASE_URL")
  })

  test("employee directory uses true server-side paging, filtering and sorting", () => {
    const dir = read("apps/web/src/components/hrms/tenant-employees.tsx")
    expect(dir).toContain("DIRECTORY_PAGE_SIZE = 50")
    expect(dir).toContain("new URLSearchParams({")
    expect(dir).toContain('params.set("employmentStatus"')
    expect(dir).toContain('params.set("departmentId"')
    expect(dir).toContain("onPageChange: (nextPage) => { setLoading(true); setPage(nextPage) }")
    expect(dir).not.toContain("EMPLOYEE_DIRECTORY_MAX")
    expect(read("apps/web/src/app/api/v1/tenant/employees/route.ts")).toContain('url.searchParams.get("sort")')
  })

  test("employee pickers search a capped options endpoint instead of a 500-row snapshot", () => {
    const options = read("apps/web/src/app/api/v1/tenant/employees/options/route.ts")
    expect(options).toContain("MAX_OPTIONS = 50")
    expect(options).toContain('requireTenant(req, "employees:read")')
    const picker = read("apps/web/src/components/hrms/employee-picker.tsx")
    expect(picker).toContain("/api/v1/tenant/employees/options?limit=20")
    for (const file of [
      "apps/web/src/components/hrms/tenant-employees.tsx",
      "apps/web/src/components/hrms/tenant-employees/employee-detail.tsx",
      "apps/web/src/components/hrms/tenant-leave.tsx",
      "apps/web/src/components/hrms/tenant-org/org-structure.tsx",
      "apps/web/src/components/hrms/tenant-org/team.tsx",
      "apps/web/src/components/hrms/tenant-recruitment.tsx",
      "apps/web/src/components/hrms/tenant-performance.tsx",
      "apps/web/src/components/hrms/tenant-payroll.tsx",
    ]) {
      expect(read(file)).not.toContain("/api/v1/tenant/employees?pageSize=500")
    }
  })

  test("annual subscriptions display the annual fee instead of the monthly price", () => {
    const detail = read("apps/web/src/components/hrms/platform-tenants/tenant-detail.tsx")
    expect(detail).toContain('sub.billingCycle === "ANNUAL" ? sub.plan.priceAnnual : sub.plan.priceMonthly')
    expect(detail).toContain('{sub?.billingCycle === "ANNUAL" ? "Annual fee" : "Monthly fee"}')
    expect(read("apps/web/src/components/hrms/tenant-billing.tsx")).toContain("/employee/year")
    expect(read("apps/web/src/components/hrms/platform-billing.tsx")).toContain('r.billingCycle === "ANNUAL" ? r.plan.priceAnnual')
  })

  test("employee picker supports keyboard navigation and active-descendant tracking", () => {
    const picker = read("apps/web/src/components/hrms/employee-picker.tsx")
    expect(picker).toContain('event.key === "ArrowDown"')
    expect(picker).toContain('event.key === "ArrowUp"')
    expect(picker).toContain('event.key === "Enter"')
    expect(picker).toContain("choose(visibleOptions[activeIndex])")
    expect(picker).toContain("aria-activedescendant=")
    expect(picker).toContain("optionRefs.current[activeIndex]?.scrollIntoView")
  })

  test("ATS pipeline is server-paged with honest per-stage totals", () => {
    const page = read("apps/web/src/components/hrms/tenant-recruitment.tsx")
    expect(page).toContain("PIPELINE_PAGE_SIZE = 100")
    expect(page).toContain("applications?page=${page}&pageSize=${PIPELINE_PAGE_SIZE}")
    expect(page).toContain("stageCounts?.[stage]")
    expect(page).not.toContain("applications?pageSize=500")
    const route = read("apps/web/src/app/api/v1/tenant/recruitment/applications/route.ts")
    expect(route).toContain("stageCounts: stageCountsByStage")
  })

  test("documents resolve only referenced employees instead of the whole roster", () => {
    const route = read("apps/web/src/app/api/v1/tenant/documents/route.ts")
    expect(route).toContain("referencedIds")
    expect(route).toContain("id: { in: referencedIds }")
    expect(route).not.toContain("employees,")
    const page = read("apps/web/src/components/hrms/tenant-misc/documents.tsx")
    expect(page).not.toContain("employees: Array<{ id: string; firstName")
  })

  test("org structure and attendance hide write controls the server would reject", () => {
    const org = read("apps/web/src/components/hrms/tenant-org/org-structure.tsx")
    expect(org).toContain('can(role, "org:manage")')
    expect(org).toContain('can(role, "leave:manage")')
    expect(org).toContain('hasShifts ? "/api/v1/tenant/shifts" : null')
    expect(org).toContain("!hasShifts ? (")
    const attendance = read("apps/web/src/components/hrms/tenant-attendance.tsx")
    expect(attendance).toContain('const canMark = can(role, "attendance:write")')
    expect(attendance).toContain("render: (r) => canMark ? (")
    expect(attendance).toContain("{dirty && canMark && (")
  })

  test("leave decisions and employee list actions follow the server's permissions", () => {
    const leave = read("apps/web/src/components/hrms/tenant-leave.tsx")
    expect(leave).toContain('can(role, "leave:approve")')
    // Own requests cannot be approved/rejected by their owner (Owner excepted).
    expect(leave).toContain('r.employee.id !== employeeId || role === "OWNER"')
    // Cancel mirrors the PATCH rule: own request or one you can approve.
    expect(leave).toContain("r.employee.id === employeeId || canApprove")
    expect(leave).not.toContain('role === "OWNER" || role === "HR_ADMIN"')

    const employees = read("apps/web/src/components/hrms/tenant-employees.tsx")
    expect(employees).toContain('can(role, "employees:write")')
    expect(employees).toContain('can(role, "employees:delete")')
    expect(employees).toContain("EXPORT_ROLES.includes(role)")
    expect(employees).toContain("{canWrite && <Button")
    expect(employees).toContain("render: (r) => canDelete ? (")
  })

  test("payroll cancel is available to the roles the server permits", () => {
    const page = read("apps/web/src/components/hrms/tenant-payroll.tsx")
    expect(page).toContain('action: "cancel"')
    expect(page).toContain('role === "PAYROLL_ADMIN"')
    const dialog = read("apps/web/src/components/hrms/tenant-payroll/run-dialog.tsx")
    expect(dialog).toContain('title: "Cancel payroll run?"')
    expect(dialog).toContain("destructive={pendingAction?.title.includes(\"Cancel\")}")
  })

  test("mobile restores a session only after server-side eligibility validation", () => {
    const app = read("apps/mobile/App.tsx")
    expect(app).toContain("api.getSession()")
    expect(app).toContain('current.surface === "tenant"')
    expect(app).toContain("Employee profile required")
    expect(read("apps/mobile/src/lib/api.ts")).toContain("getSession: async () =>")
  })

  test("www host does not serve /login and routes sign-in to /finder", () => {
    const loginPage = read("apps/web/src/app/login/page.tsx")
    expect(loginPage).toContain('if (kind !== "admin" && kind !== "tenant")')
    expect(loginPage).toContain("notFound()")
    const root = read("apps/web/src/components/hrms/app-root.tsx")
    expect(root).not.toContain('initialSection === "login"')
    const nav = read("apps/web/src/components/hrms/landing/site-nav.tsx")
    expect(nav).not.toContain('href="/login"')
    expect(nav).not.toContain("Sign in")
    expect(nav).toContain("Book now")
    const footer = read("apps/web/src/components/hrms/landing/site-footer.tsx")
    expect(footer).not.toContain('href="/login"')
    expect(footer).toContain('href="/finder"')
    const loginFooter = read("apps/web/src/components/hrms/auth/login/login-footer.tsx")
    expect(loginFooter).toContain('hostUrl(WWW_HOST, "/finder")')
    expect(loginFooter).toContain("Not your workspace?")
  })

  test("directory pagination ceiling matches the UI requests", () => {
    const server = read("apps/web/src/lib/server/api.ts")
    expect(server).toContain("export const MAX_PAGE_SIZE = 500")
    expect(server).toContain("Math.min(MAX_PAGE_SIZE,")
    for (const file of [
      "apps/web/src/components/hrms/tenant-employees.tsx",
      "apps/web/src/components/hrms/tenant-employees/employee-detail.tsx",
      "apps/web/src/components/hrms/tenant-leave.tsx",
      "apps/web/src/components/hrms/tenant-org/org-structure.tsx",
      "apps/web/src/components/hrms/tenant-org/team.tsx",
      "apps/web/src/components/hrms/tenant-recruitment.tsx",
      "apps/web/src/components/hrms/tenant-performance.tsx",
      "apps/web/src/components/hrms/tenant-payroll.tsx",
    ]) {
      expect(read(file)).not.toContain("pageSize=200")
    }
  })
})
