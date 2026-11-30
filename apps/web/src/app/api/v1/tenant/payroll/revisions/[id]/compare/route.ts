import { ok, ApiError, requireTenant, route } from "@/lib/server/api"
import { getRevision, compareRevisions } from "@/lib/server/payroll-revision-service"

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  const tid = ctx.tenant.id
  const { id } = await params
  const against = new URL(req.url).searchParams.get("against")
  if (!against) throw new ApiError(422, "against revision id is required", "MISSING_COMPARE_TARGET")
  const [current, previous] = await Promise.all([
    getRevision({ tenantId: tid, revisionId: id }),
    getRevision({ tenantId: tid, revisionId: against }),
  ])
  if (current.payrollRunId !== previous.payrollRunId) throw new ApiError(422, "Revisions belong to different runs", "INVALID_COMPARE")
  return ok({
    current: { id: current.id, version: current.version, hash: current.snapshotHash },
    previous: { id: previous.id, version: previous.version, hash: previous.snapshotHash },
    comparison: compareRevisions(previous.snapshotData, current.snapshotData),
  })
})
