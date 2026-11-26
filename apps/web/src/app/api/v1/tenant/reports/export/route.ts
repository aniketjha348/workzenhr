import { requireTenant, route, auditTenant, ApiError } from "@/lib/server/api"
import { computeReport, buildReportCsv, isReportType } from "@/lib/server/reports"
import { toCsv } from "@/lib/server/csv"

// CSV export for every report type. Same computation and the same permission
// and scope rules as the JSON report API — an export can never reveal more
// than the on-screen report does.
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "reports:read")
  const tid = ctx.tenant.id
  const type = new URL(req.url).searchParams.get("type") || "headcount"
  if (!isReportType(type)) throw new ApiError(422, `Unknown report type: ${type}`)

  const data = await computeReport(ctx, tid, type)
  const { filename, header, rows } = buildReportCsv(type, data)
  await auditTenant(tid, ctx.user, "report.exported", { meta: { type, rows: rows.length } })
  return new Response(toCsv(header, rows), {
    headers: { "Content-Type": "text/csv; charset=utf-8", "Content-Disposition": `attachment; filename="${filename}"` },
  })
})
