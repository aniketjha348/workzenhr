import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams } from "@/lib/server/api"

const schema = z.object({
  firstName: z.string().min(1).max(50),
  lastName: z.string().min(1).max(50),
  email: z.string().email(),
  phone: z.string().max(20).optional().nullable(),
  source: z.enum(["CAREER_PAGE", "REFERRAL", "LINKEDIN", "AGENCY"]).default("CAREER_PAGE"),
  resumeName: z.string().max(120).optional().nullable(),
  jobOpeningId: z.string().min(1).optional(), // optionally create application too
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const q = url.searchParams.get("q") || ""
  const stage = url.searchParams.get("stage") || ""
  const where = {
    tenantId: tid,
    ...(q ? { OR: [{ firstName: { contains: q } }, { lastName: { contains: q } }, { email: { contains: q } }] } : {}),
  }
  const [total, candidates] = await Promise.all([
    db.candidate.count({ where }),
    db.candidate.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: { applications: { include: { jobOpening: { select: { title: true } } } } },
    }),
  ])
  return ok({ total, page, pageSize, candidates })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)
  const email = body.email.toLowerCase()
  let candidate = await db.candidate.findUnique({ where: { tenantId_email: { tenantId: tid, email } } })
  if (!candidate) {
    candidate = await db.candidate.create({ data: { tenantId: tid, firstName: body.firstName, lastName: body.lastName, email, phone: body.phone || null, source: body.source, resumeName: body.resumeName || null } })
    await auditTenant(tid, ctx.user, "candidate.created", { entityType: "Candidate", entityId: candidate.id, meta: { email } })
  }
  if (body.jobOpeningId) {
    const job = await db.jobOpening.findFirst({ where: { id: body.jobOpeningId, tenantId: tid } })
    if (!job) throw new ApiError(404, "Job opening not found")
    const app = await db.application.upsert({
      where: { tenantId_jobOpeningId_candidateId: { tenantId: tid, jobOpeningId: body.jobOpeningId, candidateId: candidate.id } },
      create: { tenantId: tid, jobOpeningId: body.jobOpeningId, candidateId: candidate.id, stage: "APPLIED" },
      update: {},
    })
    await auditTenant(tid, ctx.user, "application.created", { entityType: "Application", entityId: app.id })
    return ok({ ok: true, candidate, application: app, message: `${candidate.firstName} added to ${job.title} pipeline.` }, 201)
  }
  return ok({ ok: true, candidate }, 201)
})
