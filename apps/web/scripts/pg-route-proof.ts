// ---------------------------------------------------------------------------
// Route-level proof against REAL PostgreSQL + Redis + the worker process:
// the actual handlers (not re-implemented logic) are called in-process so the
// auth guard, RLS scoping, queue dispatch and approve guard all run for real.
// ---------------------------------------------------------------------------
import { SESSION_COOKIE, loginTenantUser } from "@/lib/server/auth"
import { POST as createRun } from "@/app/api/v1/tenant/payroll/runs/route"
import { PATCH as patchRun } from "@/app/api/v1/tenant/payroll/runs/[id]/route"
import { db, platformDb } from "@/lib/db"
import { runWithTenantContext } from "@/lib/server/tenant-context"

const login = (await loginTenantUser("owner@acme.com", "Acme@123", "acme")) as { ok: boolean; reason?: string; token?: string; ctx?: { kind: string; tenant: { id: string } } }
if (!login.ok || !login.token) throw new Error("login failed: " + JSON.stringify(login.reason))
const cookie = SESSION_COOKIE + "=" + login.token
console.log("1. signed in as owner (cookie)", Boolean(login.token))

const call = async (handler: (req: Request, ctx: never) => Promise<Response>, body: unknown, id?: string) => {
  const req = new Request("http://acme.localhost:3000/api/v1/tenant/payroll/runs" + (id ? "/" + id : ""), {
    method: id ? "PATCH" : "POST",
    headers: { cookie, "content-type": "application/json", host: "acme.localhost:3000" },
    body: JSON.stringify(body),
  })
  const res = await handler(req, (id ? { params: Promise.resolve({ id }) } : {}) as never)
  const json = (await res.json().catch(() => ({}))) as Record<string, unknown>
  return { status: res.status, json }
}

const created = await call(createRun as never, { period: "2026-11", async: true, confirmMissingAttendance: true })
console.log("2. POST /payroll/runs async → " + created.status + " " + JSON.stringify({ queued: created.json.queued, jobId: created.json.jobId, message: created.json.message }))
const runId = String((created.json.run as { id?: string } | undefined)?.id || "")
const tenantId = login.ctx!.kind === "TENANT" ? login.ctx!.tenant.id : ""
if (!runId) throw new Error("no queued run id: " + JSON.stringify(created.json))

// the worker fills it
const deadline = Date.now() + 120_000
let filled = 0
while (Date.now() < deadline) {
  await new Promise((r) => setTimeout(r, 1500))
  filled = await runWithTenantContext(tenantId, () =>
    db.payslip.count({ where: { payrollRunId: runId, tenantId } }),
  )
  if (filled > 0) break
}
console.log("3. worker filled the queued run: " + filled + " payslips")

const dup = await call(createRun as never, { period: "2026-11", async: true, confirmMissingAttendance: true })
console.log("4. same period again → " + dup.status + " " + JSON.stringify({ error: dup.json.error, message: dup.json.message }))

// an empty draft must not be approvable
const emptyRun = await runWithTenantContext(tenantId, () =>
  db.payrollRun.create({
    data: { tenantId, period: "2026-04", status: "DRAFT", processedBy: "owner@acme.com" },
    select: { id: true },
  }),
)
const approveEmpty = await call(patchRun as never, { action: "approve" }, emptyRun.id)
console.log("5. approve an empty queued run → " + approveEmpty.status + " " + JSON.stringify({ error: approveEmpty.json.error }))

const approveReal = await call(patchRun as never, { action: "approve" }, runId)
console.log("6. approve the filled run → " + approveReal.status + " " + JSON.stringify({ status: (approveReal.json.run as { status?: string } | undefined)?.status }))

await platformDb.$disconnect()
