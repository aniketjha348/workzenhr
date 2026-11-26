import { readJson } from "@/lib/server/json"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, auditTenant } from "@/lib/server/api"
import { parseCsv } from "@/lib/server/csv"

// CSV bulk import: columns — firstName,lastName,email,joiningDate[,department,designation,employmentType,workLocation,phone]
const MAX_CSV_BYTES = 2 * 1024 * 1024

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "employees:write")
  const tid = ctx.tenant.id
  const contentType = req.headers.get("content-type") || ""
  const declared = Number(req.headers.get("content-length") || 0)
  if (Number.isFinite(declared) && declared > MAX_CSV_BYTES) throw new ApiError(413, "CSV file must be under 2 MB")
  let csvText = ""
  if (contentType.includes("multipart/form-data")) {
    const form = await req.formData()
    const file = form.get("file")
    if (!(file instanceof File)) throw new ApiError(422, "Attach a CSV file in the 'file' field")
    if (file.size > MAX_CSV_BYTES) throw new ApiError(413, "CSV file must be under 2 MB")
    csvText = await file.text()
  } else {
    const body = (await req.json().catch(() => ({}))) as { csv?: string }
    csvText = body.csv || ""
  }
  if (Buffer.byteLength(csvText, "utf8") > MAX_CSV_BYTES) throw new ApiError(413, "CSV content must be under 2 MB")
  if (!csvText.trim()) throw new ApiError(422, "CSV content is empty")

  const rows = parseCsv(csvText)
  if (rows.length < 2) throw new ApiError(422, "CSV must include a header row and at least one data row")
  if (rows.length > 1001) throw new ApiError(422, "CSV import is limited to 1,000 employees per batch")
  const header = rows[0].map((h) => h.toLowerCase().replace(/[^a-z]/g, ""))
  const idx = (name: string) => header.indexOf(name.toLowerCase().replace(/[^a-z]/g, ""))
  const required = ["firstname", "lastname", "email", "joiningdate"]
  for (const r of required) if (idx(r) === -1) throw new ApiError(422, `CSV is missing required column "${r}"`)

  const [depts, desigs, existingEmails, settings] = await Promise.all([
    db.department.findMany({ where: { tenantId: tid } }),
    db.designation.findMany({ where: { tenantId: tid } }),
    db.employee.findMany({ where: { tenantId: tid, deletedAt: null }, select: { email: true } }),
    db.tenantSetting.findUnique({ where: { tenantId: tid } }),
  ])
  const deptMap = new Map(depts.map((d) => [d.name.toLowerCase(), d.id]))
  const desigMap = new Map(desigs.map((d) => [d.title.toLowerCase(), d.id]))
  const emailSet = new Set(existingEmails.map((e) => e.email?.toLowerCase()))
  const sData = readJson<Record<string, unknown>>(settings?.data, {})
  const prefix = (sData.employeeCodePrefix as string) || ctx.tenant.slug.toUpperCase().slice(0, 5).replace(/-/g, "")

  const errors: { row: number; error: string }[] = []
  const toCreate: Array<Record<string, unknown>> = []
  // Sequence from the highest existing code so a deletion/import gap can never
  // collide with an existing employee code.
  const existingCodes = await db.employee.findMany({ where: { tenantId: tid, employeeCode: { startsWith: `${prefix}-E` } }, select: { employeeCode: true } })
  let seq = existingCodes.reduce((max, row) => {
    const parsed = Number.parseInt(row.employeeCode.slice(prefix.length + 2), 10)
    return Number.isFinite(parsed) && parsed > max ? parsed : max
  }, 0)

  for (let i = 1; i < rows.length; i++) {
    const r = rows[i]
    const firstName = r[idx("firstname")] || ""
    const lastName = r[idx("lastname")] || ""
    const email = (r[idx("email")] || "").toLowerCase()
    const joiningDate = r[idx("joiningdate")] || ""
    if (!firstName || !lastName || !email || !joiningDate) { errors.push({ row: i + 1, error: "Missing required field" }); continue }
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) { errors.push({ row: i + 1, error: `Invalid email "${email}"` }); continue }
    if (emailSet.has(email)) { errors.push({ row: i + 1, error: `Duplicate email "${email}"` }); continue }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(joiningDate)) { errors.push({ row: i + 1, error: `Joining date must be YYYY-MM-DD (got "${joiningDate}")` }); continue }
    const rawEmpType = idx("employmenttype") >= 0 && r[idx("employmenttype")] ? r[idx("employmenttype")].trim().toUpperCase() : "FULL_TIME"
    if (!["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"].includes(rawEmpType)) {
      errors.push({ row: i + 1, error: `Invalid employmentType "${rawEmpType}"` })
      continue
    }
    emailSet.add(email)
    toCreate.push({
      tenantId: tid,
      employeeCode: `${prefix}-E${String(++seq).padStart(3, "0")}`,
      firstName, lastName, email, joiningDate,
      phone: idx("phone") >= 0 ? r[idx("phone")] || null : null,
      departmentId: idx("department") >= 0 && r[idx("department")] ? deptMap.get(r[idx("department")].toLowerCase()) || null : null,
      designationId: idx("designation") >= 0 && r[idx("designation")] ? desigMap.get(r[idx("designation")].toLowerCase()) || null : null,
      employmentType: rawEmpType,
      workLocation: idx("worklocation") >= 0 ? r[idx("worklocation")] || null : null,
      employmentStatus: "ACTIVE",
      emergencyContact: "{}",
      assets: JSON.stringify([{ date: new Date().toISOString(), title: "Imported via CSV", detail: `Batch import by ${ctx.user.name}` }]),
    })
  }

  // Subscription Plan Employee Limit Gate
  if (toCreate.length > 0) {
    const tenant = await platformDb.tenant.findUnique({
      where: { id: tid },
      include: { subscription: { include: { plan: true } } },
    })
    const plan = tenant?.subscription?.plan
    if (plan && plan.maxEmployees > 0) {
      const activeCount = await db.employee.count({
        where: { tenantId: tid, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
      })
      if (activeCount + toCreate.length > plan.maxEmployees) {
        throw new ApiError(
          409,
          `Importing ${toCreate.length} employees would exceed your plan limit of ${plan.maxEmployees} employees (current active: ${activeCount}). Please upgrade your plan.`,
          "PLAN_LIMIT_EXCEEDED"
        )
      }
    }
  }

  let created = 0
  if (toCreate.length > 0) {
    const result = await db.employee.createMany({ data: toCreate as never })
    created = result.count
  }
  await auditTenant(tid, ctx.user, "employee.bulk_imported", { entityType: "Employee", meta: { created, failed: errors.length } })
  return ok({ ok: true, created, failed: errors.length, errors }, 201)
})
