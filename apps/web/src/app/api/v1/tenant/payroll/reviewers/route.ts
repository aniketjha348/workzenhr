import { z } from "zod"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { getReviewers, setReviewers, type PayrollReviewer } from "@/lib/server/payroll-reviewers"

const schema = z.object({
  reviewers: z.array(z.object({
    email: z.string().email(),
    name: z.string().min(1).max(120),
    type: z.enum(["INTERNAL_ACCOUNTANT", "FINANCE_CONTROLLER", "EXTERNAL_CA"]),
    active: z.boolean().default(true),
  })).max(10),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  return ok({ reviewers: await getReviewers(ctx.tenant.id) })
})

export const PUT = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const body = await parseBody(req, schema)
  const reviewers: PayrollReviewer[] = body.reviewers
  const emails = reviewers.map((r) => r.email.toLowerCase())
  if (new Set(emails).size !== emails.length) throw new ApiError(422, "Duplicate reviewer emails", "DUPLICATE_REVIEWER")
  await setReviewers(ctx.tenant.id, reviewers)
  await auditTenant(ctx.tenant.id, ctx.user, "payroll.reviewers.updated", {
    entityType: "TenantSetting",
    meta: { count: reviewers.length, types: reviewers.map((r) => r.type) },
  })
  return ok({ reviewers })
})
