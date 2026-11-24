import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, pageParams, enumParam } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const stage = enumParam(url.searchParams.get("stage"), ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const, "stage")
  const jobId = url.searchParams.get("jobOpeningId") || ""
  const where = { tenantId: tid, ...(stage ? { stage } : {}), ...(jobId ? { jobOpeningId: jobId } : {}) }
  const [total, applications] = await Promise.all([
    db.application.count({ where }),
    db.application.findMany({
      where, orderBy: { updatedAt: "desc" }, skip, take,
      include: {
        candidate: { select: { id: true, firstName: true, lastName: true, email: true, phone: true, source: true, resumeName: true } },
        jobOpening: { select: { id: true, title: true } },
        _count: { select: { interviews: true } },
      },
    }),
  ])
  return ok({ total, page, pageSize, applications })
})

const createSchema = z.object({ jobOpeningId: z.string().min(1), candidateId: z.string().min(1) })

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const job = await db.jobOpening.findFirst({ where: { id: body.jobOpeningId, tenantId: tid } })
  if (!job) throw new ApiError(404, "Job opening not found")
  const candidate = await db.candidate.findFirst({ where: { id: body.candidateId, tenantId: tid } })
  if (!candidate) throw new ApiError(404, "Candidate not found")
  const app = await db.application.upsert({
    where: { tenantId_jobOpeningId_candidateId: { tenantId: tid, jobOpeningId: job.id, candidateId: candidate.id } },
    create: { tenantId: tid, jobOpeningId: job.id, candidateId: candidate.id, stage: "APPLIED" },
    update: {},
  })
  return ok({ ok: true, application: app, message: `${candidate.firstName} added to ${job.title}.` }, 201)
})
