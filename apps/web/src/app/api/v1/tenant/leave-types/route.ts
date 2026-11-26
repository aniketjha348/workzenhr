import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const schema = z.object({
  code: z.string().min(1).max(8),
  name: z.string().min(1).max(60),
  annualDays: z.number().int().min(0).max(365),
  paid: z.boolean().default(true),
  requiresApproval: z.boolean().default(true),
  carryForwardCap: z.number().min(0).max(365).default(0),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "leave:read")
  const types = await db.leaveType.findMany({ where: { tenantId: ctx.tenant.id }, orderBy: { createdAt: "asc" } })
  return ok({ leaveTypes: types })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:manage")
  const body = await parseBody(req, schema)
  const dupe = await db.leaveType.findFirst({ where: { tenantId: ctx.tenant.id, code: body.code } })
  if (dupe) throw new ApiError(409, "A leave type with this code already exists")
  const lt = await db.leaveType.create({ data: { tenantId: ctx.tenant.id, ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "leave_type.created", { entityType: "LeaveType", entityId: lt.id })
  return ok({ ok: true, leaveType: lt }, 201)
})
