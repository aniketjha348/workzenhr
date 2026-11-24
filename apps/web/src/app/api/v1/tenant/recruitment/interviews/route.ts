import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, pageParams, enumParam } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["SCHEDULED", "COMPLETED", "CANCELLED"] as const, "status")
  const where = { tenantId: tid, ...(status ? { status } : {}) }
  const [total, interviews] = await Promise.all([
    db.interview.count({ where }),
    db.interview.findMany({
      where, orderBy: { scheduledFor: "asc" }, skip, take,
      include: {
        application: {
          include: {
            candidate: { select: { firstName: true, lastName: true, email: true } },
            jobOpening: { select: { title: true } },
          },
        },
      },
    }),
  ])
  return ok({ total, page, pageSize, interviews })
})

const createSchema = z.object({
  applicationId: z.string().min(1),
  round: z.number().int().min(1).max(6).default(1),
  scheduledFor: z.string().min(10),
  mode: z.enum(["VIDEO", "PHONE", "ONSITE"]).default("VIDEO"),
  interviewerId: z.string().optional().nullable(),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const app = await db.application.findFirst({ where: { id: body.applicationId, tenantId: tid }, include: { candidate: true, jobOpening: true } })
  if (!app) throw new ApiError(404, "Application not found")
  if (["HIRED", "REJECTED"].includes(app.stage)) throw new ApiError(409, "Cannot schedule interviews for closed applications")
  if (body.interviewerId) {
    const interviewer = await db.employee.findFirst({ where: { id: body.interviewerId, tenantId: tid, deletedAt: null } })
    if (!interviewer) throw new ApiError(422, "Invalid interviewer")
  }
  const interview = await db.interview.create({ data: { tenantId: tid, ...body } })
  if (app.stage === "APPLIED" || app.stage === "SCREENING") {
    await db.application.update({ where: { id: app.id }, data: { stage: "INTERVIEW" } })
  }
  return ok({ ok: true, interview, message: `Interview scheduled with ${app.candidate.firstName} for ${app.jobOpening.title}.` }, 201)
})
