import { afterEach, describe, expect, test } from "bun:test"
import { createHmac } from "node:crypto"
import { toCsv } from "../src/lib/server/csv"
import { generateOpaqueToken, hashOtp, hashToken, safeEqualHex } from "../src/lib/server/tokens"
import { verifyPaymentSignature, verifyWebhookSignature } from "../src/lib/server/razorpay"
import { canViewAnnouncement, canViewSensitiveEmployee } from "../src/lib/server/authorization"
import { assertPayrollReporter } from "../src/lib/server/api"
import { enumParam, ApiError } from "../src/lib/server/api"
import type { TenantCtx } from "../src/lib/server/auth"

const originalSecrets = {
  key: process.env.RAZORPAY_KEY_SECRET,
  webhook: process.env.RAZORPAY_WEBHOOK_SECRET,
  mock: process.env.RAZORPAY_MOCK,
}
afterEach(() => {
  if (originalSecrets.key === undefined) delete process.env.RAZORPAY_KEY_SECRET
  else process.env.RAZORPAY_KEY_SECRET = originalSecrets.key
  if (originalSecrets.webhook === undefined) delete process.env.RAZORPAY_WEBHOOK_SECRET
  else process.env.RAZORPAY_WEBHOOK_SECRET = originalSecrets.webhook
  if (originalSecrets.mock === undefined) delete process.env.RAZORPAY_MOCK
  else process.env.RAZORPAY_MOCK = originalSecrets.mock
})

describe("CSV formula injection", () => {
  test("neutralizes every spreadsheet formula prefix", () => {
    const csv = toCsv(["value"], [["=1+1"], ["+1"], ["-1"], ["@SUM(A1)"], ["\tcmd"], ["\rcmd"]])
    expect(csv).toContain("'=1+1")
    expect(csv).toContain("'+1")
    expect(csv).toContain("'-1")
    expect(csv).toContain("'@SUM")
    expect(csv).toContain("'\tcmd")
    expect(csv).toContain("'\rcmd")
  })
})

describe("opaque tokens and OTP hashes", () => {
  test("tokens are unique and only hashes are comparable", () => {
    const first = generateOpaqueToken()
    const second = generateOpaqueToken()
    expect(first).not.toBe(second)
    expect(first.length).toBeGreaterThanOrEqual(40)
    expect(hashToken(first)).not.toBe(first)
    expect(safeEqualHex(hashOtp("123456"), hashOtp("123456"))).toBe(true)
    expect(safeEqualHex(hashOtp("123456"), hashOtp("654321"))).toBe(false)
  })
})

describe("payment signatures", () => {
  test("accepts exact raw-body webhook signatures and rejects tampering", () => {
    process.env.RAZORPAY_WEBHOOK_SECRET = "test_webhook_secret"
    const body = '{"event":"order.paid", "payload":{}}'
    const signature = createHmac("sha256", "test_webhook_secret").update(body).digest("hex")
    expect(verifyWebhookSignature(body, signature)).toBe(true)
    expect(verifyWebhookSignature(body.replace("paid", "failed"), signature)).toBe(false)
  })

  test("accepts valid checkout signatures only", () => {
    process.env.RAZORPAY_KEY_SECRET = "test_key_secret"
    process.env.RAZORPAY_MOCK = "false"
    const signature = createHmac("sha256", "test_key_secret").update("order_1|pay_1").digest("hex")
    expect(verifyPaymentSignature("order_1", "pay_1", signature)).toBe(true)
    expect(verifyPaymentSignature("order_1", "pay_2", signature)).toBe(false)
  })
})

describe("resource-level policy helpers", () => {
  const ctx = (role: string, employeeId: string | null = "emp_1"): TenantCtx => ({
    kind: "TENANT",
    user: { id: "user_1", email: "user@example.com", name: "User", role, status: "ACTIVE", employeeId },
    tenant: { id: "tenant_1", slug: "acme", name: "Acme", status: "ACTIVE", branding: {} },
  })

  test("employees cannot see unpublished or other-department announcements", () => {
    const employee = ctx("EMPLOYEE")
    expect(canViewAnnouncement(employee, { audience: "ALL", departmentId: null, publishedAt: new Date() }, null)).toBe(true)
    expect(canViewAnnouncement(employee, { audience: "ALL", departmentId: null, publishedAt: null }, null)).toBe(false)
    expect(canViewAnnouncement(employee, { audience: "DEPARTMENT", departmentId: "dept_2", publishedAt: new Date() }, "dept_1")).toBe(false)
    expect(canViewAnnouncement(ctx("HR_ADMIN"), { audience: "DEPARTMENT", departmentId: "dept_2", publishedAt: null }, "dept_1")).toBe(true)
  })

  test("sensitive employee fields are limited to HR and payroll roles", () => {
    expect(canViewSensitiveEmployee(ctx("HR_ADMIN"))).toBe(true)
    expect(canViewSensitiveEmployee(ctx("PAYROLL_ADMIN"))).toBe(true)
    expect(canViewSensitiveEmployee(ctx("RECRUITER"))).toBe(false)
    expect(canViewSensitiveEmployee(ctx("TEAM_LEAD"))).toBe(false)
  })

  test("enum query parameters fail closed", () => {
    expect(enumParam("ACTIVE", ["ACTIVE", "SUSPENDED"] as const, "status")).toBe("ACTIVE")
    expect(() => enumParam("DROP", ["ACTIVE", "SUSPENDED"] as const, "status")).toThrow(ApiError)
  })

  test("managers cannot read organization-wide payroll reports", () => {
    expect(() => assertPayrollReporter(ctx("DEPT_MANAGER"))).toThrow(ApiError)
    expect(() => assertPayrollReporter(ctx("TEAM_LEAD"))).toThrow(ApiError)
    expect(() => assertPayrollReporter(ctx("PAYROLL_ADMIN"))).not.toThrow()
  })
})
