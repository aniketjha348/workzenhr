import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers } from "@/lib/server/api"
import { getRevision } from "@/lib/server/payroll-revision-service"
import { getReviewers, assertReviewerEmail } from "@/lib/server/payroll-reviewers"

const submitSchema = z.object({ action: z.literal("submit") })
const decisionSchema = z.object({
  action: z.enum(["approve", "reject"]),
  reason: z.string().min(1).max(500).optional(),
  comment: z.string().max(1000).optional(),
  attachmentRef: z.string().max(300).optional(),
})

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  const { id } = await params
  return ok({ revision: await getRevision({ tenantId: ctx.tenant.id, revisionId: id }) })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const revision = await db.payrollRevision.findFirst({ where: { id, tenantId: tid } })
  if (!revision) throw new ApiError(404, "Payroll revision not found")

  const raw = await req.json().catch(() => null)
  const parsed = submitSchema.safeParse(raw)
  if (parsed.success) {
    if (revision.status !== "DRAFT") throw new ApiError(409, "Only draft revisions can be submitted", "REVISION_STATE")
    if (revision.snapshotHash === "") throw new ApiError(409, "Revision snapshot is invalid", "BAD_SNAPSHOT")
    const reviewers = await getReviewers(tid)
    const updated = await db.payrollRevision.updateMany({
      where: { id, tenantId: tid, status: "DRAFT" },
      data: { status: "SUBMITTED", submittedAt: new Date() },
    })
    if (updated.count !== 1) throw new ApiError(409, "Revision state changed; refresh and try again")
    if (reviewers.length) {
      await db.payrollReview.createMany({
        data: reviewers.map((r) => ({
          tenantId: tid,
          revisionId: id,
          reviewerType: r.type,
          reviewerEmail: r.email,
          status: "PENDING",
        })),
      })
      await notifyTenantUsers(tid, {
        toEmails: reviewers.map((r) => r.email),
        title: "Payroll review requested",
        body: `Payroll revision v${revision.version} is ready for review.`,
        kind: "INFO",
      })
    } else {
      // No additional reviewer configured: company chose the no-reviewer path.
      // The revision still exists and is bound to its hash; final internal
      // approval below is the only remaining gate.
      await db.payrollRevision.updateMany({
        where: { id, tenantId: tid, status: "SUBMITTED" },
        data: { status: "APPROVED", approvedBy: ctx.user.email, approvedAt: new Date() },
      })
    }
    await db.payrollRun.updateMany({ where: { id: revision.payrollRunId, tenantId: tid }, data: { status: "IN_REVIEW" } })
    await auditTenant(tid, ctx.user, "payroll.revision.submitted", { entityType: "PayrollRevision", entityId: id, meta: { version: revision.version, reviewers: reviewers.length } })
    return ok({ ok: true, status: reviewers.length ? "SUBMITTED" : "APPROVED" })
  }

  const decision = decisionSchema.parse(raw)
  const reviewers = await getReviewers(tid)
  const reviewer = assertReviewerEmail(reviewers, ctx.user.email)
  if (revision.status !== "SUBMITTED") throw new ApiError(409, "Revision is not awaiting review", "REVISION_STATE")
  const pending = await db.payrollReview.findFirst({ where: { tenantId: tid, revisionId: id, reviewerEmail: ctx.user.email.toLowerCase(), status: "PENDING" } })
  if (!pending) throw new ApiError(403, "No pending review for this user", "NO_PENDING_REVIEW")
  if (decision.action === "reject" && !decision.reason) {
    throw new ApiError(422, "A reason is required to reject payroll", "REASON_REQUIRED")
  }

  await db.$transaction(async (tx) => {
    await tx.payrollReview.updateMany({
      where: { id: pending.id, tenantId: tid, status: "PENDING" },
      data: {
        status: decision.action === "approve" ? "APPROVED" : "REJECTED",
        decisionAt: new Date(),
        reason: decision.reason ?? null,
        comment: decision.comment ?? null,
        attachmentRef: decision.attachmentRef ?? null,
      },
    })
    if (decision.action === "reject") {
      await tx.payrollRevision.updateMany({
        where: { id, tenantId: tid, status: "SUBMITTED" },
        data: { status: "REJECTED", rejectedBy: ctx.user.email, rejectedAt: new Date(), rejectionReason: decision.reason },
      })
      await tx.payrollRun.updateMany({ where: { id: revision.payrollRunId, tenantId: tid }, data: { status: "DRAFT" } })
      return
    }
    const remaining = await tx.payrollReview.count({ where: { tenantId: tid, revisionId: id, status: "PENDING" } })
    if (remaining === 0) {
      await tx.payrollRevision.updateMany({
        where: { id, tenantId: tid, status: "SUBMITTED" },
        data: { status: "APPROVED", approvedBy: ctx.user.email, approvedAt: new Date() },
      })
    }
  })
  await auditTenant(tid, ctx.user, decision.action === "approve" ? "payroll.review.approved" : "payroll.review.rejected", {
    entityType: "PayrollRevision",
    entityId: id,
    meta: { version: revision.version, reviewerType: reviewer.type, reason: decision.reason ?? null },
  })
  return ok({ ok: true, action: decision.action })
})
