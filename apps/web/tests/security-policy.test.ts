import { describe, expect, test } from "bun:test"
import { readFileSync, readdirSync, statSync } from "node:fs"
import { join } from "node:path"
import { disabledModuleKeys, disabledNavKeys } from "../src/lib/server/global-settings"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, path), "utf8")
const WEB = "apps/web/src"

const count = (haystack: string, needle: string) => haystack.split(needle).length - 1

function routeFiles(dir: string): string[] {
  const out: string[] = []
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry)
    if (statSync(full).isDirectory()) out.push(...routeFiles(full))
    else if (entry === "route.ts") out.push(full)
  }
  return out
}

describe("SEC-DOC-01 document access policy", () => {
  const policy = read(`${WEB}/lib/server/document-policy.ts`)
  const list = read(`${WEB}/app/api/v1/tenant/documents/route.ts`)
  const detail = read(`${WEB}/app/api/v1/tenant/documents/[id]/route.ts`)

  test("one policy module exposes list, record and admin-only predicates", () => {
    expect(policy).toContain("export async function canAccessDocument")
    expect(policy).toContain("export async function documentVisibilityWhere")
    expect(policy).toContain("export function canManageAdminOnlyDocuments")
  })

  test("list uses the shared visibility filter", () => {
    expect(list).toContain("documentVisibilityWhere(ctx)")
    expect(list).not.toContain("function canAccess")
  })

  test("GET, PATCH and DELETE all check canAccessDocument", () => {
    expect(count(detail, "canAccessDocument(ctx, doc)")).toBe(3)
    expect(detail).not.toContain("function canAccess")
  })

  test("ADMIN_ONLY is owner/HR-admin only on create and update", () => {
    expect(list).toContain("parsed.accessLevel === \"ADMIN_ONLY\" && !canManageAdminOnlyDocuments(ctx)")
    expect(detail).toContain("body.accessLevel === \"ADMIN_ONLY\" && !canManageAdminOnlyDocuments(ctx)")
  })

  test("org-wide SELF documents stay readable by every staff role", () => {
    expect(policy).toContain('doc.accessLevel === "SELF" && doc.employeeId === null')
    expect(policy).toContain("{ accessLevel: \"SELF\", employeeId: null }")
  })

  test("upload rejects oversized files before and after reading", () => {
    expect(list).toContain("const MAX_SIZE = 5 * 1024 * 1024")
    expect(list).toContain("declared > MAX_SIZE")
    expect(list).toContain("file.size > MAX_SIZE")
  })
})

describe("SEC-ATT-01 attendance manager scoping", () => {
  const collection = read(`${WEB}/app/api/v1/tenant/attendance/route.ts`)
  const detail = read(`${WEB}/app/api/v1/tenant/attendance/[id]/route.ts`)

  test("bulk attendance rejects unknown and out-of-scope employees", () => {
    expect(collection).toContain("employeeScope(ctx, ORG_ATTENDANCE_ROLES)")
    expect(collection).toContain("Unknown employee in attendance marks")
    expect(collection).toContain("You can only mark attendance for yourself and your team")
  })

  test("corrections check the record's employee against the same scope", () => {
    expect(detail).toContain("employeeScope(ctx, ORG_ATTENDANCE_ROLES)")
    expect(detail).toContain("scope.includes(rec.employeeId)")
    expect(detail).toContain("rec.employeeId !== ctx.user.employeeId")
  })
})

describe("SEC-PERF-01 performance creation scoping", () => {
  for (const file of ["goals/route.ts", "reviews/route.ts"]) {
    const source = read(`${WEB}/app/api/v1/tenant/performance/${file}`)

    test(`${file} only assigns to self or managed employees`, () => {
      expect(source).toContain("body.employeeId !== ctx.user.employeeId")
      expect(source).toContain("canManageEmployee(ctx, body.employeeId)")
    })
  }

  test("reviews constrain the reviewer to self or the reporting line", () => {
    const reviews = read(`${WEB}/app/api/v1/tenant/performance/reviews/route.ts`)
    expect(reviews).toContain("body.reviewerId !== ctx.user.employeeId && !(await canManageEmployee(ctx, body.reviewerId))")
  })
})

describe("SEC-TOK-01 raw tokens are a delivery fallback only", () => {
  const team = read(`${WEB}/app/api/v1/tenant/team/route.ts`)
  const platform = read(`${WEB}/app/api/v1/platform/tenants/[id]/actions/route.ts`)
  const forgot = read(`${WEB}/app/api/v1/auth/forgot-password/route.ts`)
  const reset = read(`${WEB}/app/api/v1/auth/reset-password/route.ts`)
  const shared = read(`${WEB}/lib/server/password-reset.ts`)

  test("tenant team returns resetToken only when mail failed", () => {
    expect(team).toContain("resetIssued && !delivered ? { resetToken: resetIssued.token } : {}")
    expect(team).toContain("issuePasswordResetToken")
  })

  test("privileged password resets require the Owner", () => {
    expect(team).toContain("TENANT_ADMIN_ROLES.has(target.role) && ctx.user.role !== \"OWNER\"")
  })

  test("platform admin reset emails the link and hides the token on success", () => {
    expect(platform).toContain("issuePasswordResetToken")
    expect(platform).toContain("...(delivered ? {} : { resetToken: issued.token })")
  })

  test("forgot-password delegates to the shared generator and never returns the token", () => {
    expect(forgot).toContain("issuePasswordResetToken")
    expect(forgot).not.toContain("return NextResponse.json({ ok: true, token")
  })

  test("every reset flow issues the token format /auth/reset-password accepts", () => {
    // The admin flows used to mint base64url invitation tokens that the reset
    // endpoint (64 hex + password_reset_tokens row) always rejected.
    expect(shared).toContain('randomBytes(32).toString("hex")')
    expect(reset).toContain("/^[a-f0-9]{64}$/i")
    expect(shared).toContain("platformDb.passwordResetToken.create")
    // The reset branch locks the account with an unknowable hash ...
    expect(team).toContain("generateResetToken()")
    // ... and no longer reuses the invitation token as the account password.
    expect(team).not.toContain("data.passwordHash = hashPassword(invite.token)")
    expect(platform).not.toContain("createInvitation()")
  })
})

describe("SEC-CSRF-01 same-origin guard", () => {
  const api = read(`${WEB}/lib/server/api.ts`)

  test("route() rejects cross-origin mutations", () => {
    expect(api).toContain("export function assertSameOrigin")
    expect(api).toContain("assertSameOrigin(req)")
    expect(api).toContain("\"CSRF\"")
    expect(api).toContain("Cross-origin request blocked")
  })
})

describe("password policy is shared", () => {
  test("every password-setting endpoint imports passwordSchema", () => {
    const files = [
      "app/api/v1/auth/signup/route.ts",
      "app/api/v1/auth/reset-password/route.ts",
      "app/api/v1/auth/invite/accept/route.ts",
      "app/api/v1/platform/users/route.ts",
      "app/api/v1/platform/tenants/route.ts",
      "app/api/v1/tenant/team/route.ts",
    ]
    for (const file of files) expect(read(`${WEB}/${file}`)).toContain("passwordSchema")
  })
})

describe("tenant [id] routes stay tenant-scoped", () => {
  test("every collection [id] route resolves the record with tenantId", () => {
    const files = routeFiles(join(root, WEB, "app/api/v1/tenant")).filter((file) => file.includes("[id]") || file.includes("[pid]"))
    expect(files.length).toBeGreaterThan(10)
    for (const file of files) {
      const source = readFileSync(file, "utf8")
      // either the route scopes by tenantId directly, or it delegates to a
      // shared loader that does (e.g. the payslip routes)
      expect(source.includes("tenantId") || source.includes("loadPayslipForViewer")).toBe(true)
    }
  })
})

describe("SEC-CSP-01 response hardening", () => {
  const config = read("apps/web/next.config.ts")

  test("CSP and HSTS are set", () => {
    expect(config).toContain("Content-Security-Policy")
    expect(config).toContain("object-src 'none'")
    expect(config).toContain("frame-ancestors 'self'")
    expect(config).toContain("Strict-Transport-Security")
  })
})

describe("PRIV-DEMO-01 demo-lead retention", () => {
  const policy = read(`${WEB}/lib/lead-retention.ts`)
  const sweep = read(`${WEB}/lib/server/lead-retention.ts`)
  const cron = read(`${WEB}/app/api/v1/platform/cron/maintenance/route.ts`)
  const leads = read(`${WEB}/components/hrms/platform-leads.tsx`)

  test("retention window is configurable with a 180-day default", () => {
    expect(policy).toContain("DEFAULT_LEAD_RETENTION_DAYS = 180")
    expect(policy).toContain("LEAD_RETENTION_DAYS")
  })

  test("the sweep anonymises contact PII instead of deleting the audit event", () => {
    expect(sweep).toContain("redactLeadActor(row.actorEmail)")
    expect(sweep).toContain("redactLeadMeta(row.meta)")
    expect(sweep).toContain('action: LEAD_ACTION')
    expect(policy).toContain("piiPurged: true")
  })

  test("maintenance cron runs the lead retention sweep", () => {
    expect(cron).toContain("purgeExpiredLeadPii()")
    expect(cron).toContain("leads")
  })

  test("purged rows never surface as leads", () => {
    expect(leads).toContain("l.meta?.piiPurged")
  })
})

describe("SEC-LEAVE-01 on-behalf leave filing", () => {
  const leave = read(`${WEB}/app/api/v1/tenant/leave-requests/route.ts`)

  test("POST files for another employee only via canManageEmployee, not a role!=EMPLOYEE bypass", () => {
    expect(leave).toContain("canManageEmployee(ctx, body.employeeId)")
    expect(leave).not.toContain('ctx.user.role !== "EMPLOYEE"')
  })

  test("on-behalf denial is fail-closed with an explicit 403", () => {
    expect(leave).toContain('"You can only file leave for yourself or employees you manage"')
    expect(leave).toContain('"NO_PERMISSION")')
  })
})

describe("SEC-MAINT-01 maintenance mode enforcement", () => {
  const login = read(`${WEB}/app/api/v1/auth/login/route.ts`)
  const signup = read(`${WEB}/app/api/v1/auth/signup/route.ts`)

  test("tenant logins are blocked with 503 while maintenance mode is on", () => {
    expect(login).toContain("getGlobalSettings")
    expect(login).toContain('"MAINTENANCE")')
    expect(login).toContain('kind === "TENANT"')
  })

  test("self-service signups are paused during maintenance too", () => {
    expect(signup).toContain("getGlobalSettings")
    expect(signup).toContain('"MAINTENANCE")')
  })

  test("platform logins are never blocked by maintenance mode", () => {
    // the gate sits inside a TENANT-only branch, before any cookie is issued
    const gate = login.slice(login.indexOf("Maintenance mode blocks tenant logins"), login.indexOf("const token ="))
    expect(gate).toContain('kind === "TENANT"')
    expect(gate).not.toContain('kind === "PLATFORM"')
  })
})

describe("SEC-FLAG-01 feature flag runtime enforcement", () => {
  const api = read(`${WEB}/lib/server/api.ts`)
  const session = read(`${WEB}/app/api/v1/auth/session/route.ts`)

  test("a disabled module wins over any plan in assertPlanModule", () => {
    expect(api).toContain("disabledModuleKeys(settings.featureFlags)")
    expect(api).toContain('"MODULE_DISABLED")')
  })

  test("the session filters disabled modules and exposes disabled nav keys", () => {
    expect(session).toContain("disabledModuleKeys(settings.featureFlags)")
    expect(session).toContain("disabledNavKeys(settings.featureFlags)")
  })

  test("flag → module mapping and fail-open defaults", () => {
    expect(disabledModuleKeys({})).toEqual(new Set())
    expect(disabledModuleKeys({ recruitment: true, performance: false, payrollIndia: false })).toEqual(new Set(["performance", "payroll"]))
    expect(disabledNavKeys({ ess: false, documents: true })).toEqual(new Set(["ess"]))
    expect(disabledNavKeys({})).toEqual(new Set())
  })
})

describe("UX-PAGE-01 server-side pagination", () => {
  const documents = read(`${WEB}/app/api/v1/tenant/documents/route.ts`)
  const documentsUi = read(`${WEB}/components/hrms/tenant-misc/documents.tsx`)
  const leave = read(`${WEB}/app/api/v1/tenant/leave-requests/route.ts`)
  const leaveUi = read(`${WEB}/components/hrms/tenant-leave.tsx`)

  test("documents list pages on the server instead of a 500-row cap", () => {
    expect(documents).toContain("pageParams(url, 20)")
    expect(documents).toContain("skip, take")
    expect(documents).not.toContain("take: 500")
    expect(documentsUi).toContain("server={{")
  })

  test("leave inbox pages and filters on the server with scoped status counts", () => {
    expect(leave).toContain("pageParams(url)")
    expect(leave).toContain("groupBy({ by: [\"status\"]")
    expect(leave).toContain("statusCounts")
    expect(leaveUi).toContain("server={{")
    expect(leaveUi).toContain("statusCounts")
  })
})

describe("SEC-AUTH-02 staging cannot leak credentials or spoof its own IP", () => {
  const otp = read(`${WEB}/lib/server/otp/service.ts`)
  const api = read(`${WEB}/lib/server/api.ts`)
  const auth = read(`${WEB}/lib/server/auth.ts`)

  test("demo OTP requires an explicit opt-in, not merely a non-production env", () => {
    expect(otp).toContain('process.env.OTP_DEMO_MODE === "true"')
    expect(otp).not.toContain("APP_ENV !== \"production\"")
  })

  test("X-Real-IP is only trusted behind a configured proxy", () => {
    expect(api).toContain('const realIp = trustedHops > 0 ? req.headers.get("x-real-ip")?.trim() : null')
  })

  test("conflicting session credentials are rejected, never silently preferred", () => {
    expect(auth).toContain("CREDENTIAL_CONFLICT")
    expect(auth).toContain("cookieToken !== bearerToken")
  })

  test("bearer tokens are not accepted from a browser context", () => {
    expect(auth).toContain("BEARER_NOT_ALLOWED")
    expect(auth).toContain('req.headers.get("origin")')
  })
})
