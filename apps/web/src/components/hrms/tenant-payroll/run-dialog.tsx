"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { money, periodLabel, localDateInput } from "@/lib/client/format"
import { LoadingRows, ErrorState, PageHeader, StatusBadge, DataTable, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { ArrowLeft, Loader2 } from "lucide-react"
import { fmtEffective } from "./rule-panel"
import type { RunRow } from "./types"

export interface PendingAction { title: string; desc: string; run: (r: RunRow) => void | Promise<void>; runRow: RunRow }

export function RunDetailDialog({ run, onOpenChange, canManage, canApprove, canCancel, onApprove, onPay, onCancel, working, onOpenPayslip }: {
  run: RunRow | null; onOpenChange: (v: boolean) => void; canManage: boolean; canApprove: boolean; canCancel: boolean
  onApprove: (r: RunRow) => void; onPay: (r: RunRow) => void; onCancel: (r: RunRow) => void; working: boolean
  onOpenPayslip: (runId: string, payslipId: string) => void
}) {
  const [pendingAction, setPendingAction] = useState<PendingAction | null>(null)
  const [emailBusy, setEmailBusy] = useState(false)
  const { data, loading, error, refresh } = useApi<{
    run: RunRow
    payslips: Array<{ id: string; gross: number; totalEarnings: number; totalDeductions: number; netPay: number; employee: { id: string; firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }; earnings: Array<{ name: string; amount: number }>; deductions: Array<{ name: string; amount: number }>; taxBreakup: Record<string, Record<string, unknown>> }>
  }>(run ? `/api/v1/tenant/payroll/runs/${run.id}` : null, [run?.id])

  const columns: Column<NonNullable<typeof data>["payslips"][number]>[] = [
    { key: "emp", header: "Employee", sortValue: (p) => p.employee.employeeCode, render: (p) => <div><p className="font-medium">{p.employee.firstName} {p.employee.lastName}</p><p className="text-xs text-stone-400">{p.employee.employeeCode}{p.employee.department ? ` · ${p.employee.department.name}` : ""}</p></div> },
    { key: "days", header: "Days", hideOnMobile: true, sortValue: (p) => Number(p.taxBreakup?.lopDays ?? 0), render: (p) => {
      const lop = Number(p.taxBreakup?.lopDays ?? 0)
      const dim = Number(p.taxBreakup?.daysInPeriod ?? 0)
      if (!dim) return <span className="text-stone-300">—</span>
      return lop > 0 ? <span className="tabular-nums text-amber-700" title={`${lop} LOP days`}>{dim - lop}/{dim}</span> : <span className="tabular-nums text-stone-500">{dim}/{dim}</span>
    } },
    { key: "gross", header: "Gross", sortValue: (p) => p.gross, render: (p) => <span className="tabular-nums">{money(p.gross)}</span> },
    { key: "ded", header: "Deductions", hideOnMobile: true, render: (p) => <span className="tabular-nums text-rose-600">{money(p.totalDeductions)}</span> },
    { key: "net", header: "Net pay", sortValue: (p) => p.netPay, render: (p) => <span className="font-medium tabular-nums">{money(p.netPay)}</span> },
    { key: "view", header: "", render: () => <span className="text-xs font-medium text-emerald-700">Payslip →</span>, className: "text-right" },
  ]

  // Rule versions are stamped into each payslip. A run can span different
  // effective dates, so collect every (key, version, effectiveFrom) triple
  // instead of trusting the first payslip's date for the whole set.
  const stamps = collectRuleStamps(data?.payslips || [])
  const lopCount = (data?.payslips || []).filter((p) => Number(p.taxBreakup?.lopDays ?? 0) > 0).length

  return (
    <>
    <Dialog open={!!run} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>Payroll{run ? ` — ${periodLabel(run.period)}` : ""}</DialogTitle>
          <DialogDescription>Run details, payslips and statutory export files.</DialogDescription>
        </DialogHeader>
        {run && (error ? (
          <ErrorState message={error} onRetry={refresh} />
        ) : loading || !data ? (
          <LoadingRows rows={5} />
        ) : (
          <DialogBody className="space-y-3">
            <RunDetailBody
              data={data}
              columns={columns}
              stamps={stamps}
              lopCount={lopCount}
              canApprove={canApprove}
              canCancel={canCancel}
              onApprove={onApprove}
              onPay={onPay}
              onCancel={onCancel}
              working={working}
              emailBusy={emailBusy}
              setEmailBusy={setEmailBusy}
              setPendingAction={setPendingAction}
              onSelectPayslip={(pid) => { onOpenChange(false); onOpenPayslip(run.id, pid) }}
              pageSize={8}
            />
          </DialogBody>
        ))}
      </DialogContent>
    </Dialog>
    <RunActionConfirm pendingAction={pendingAction} setPendingAction={setPendingAction} working={working} />
    </>
  )
}

export function RunDetailView({ run, onBack, canApprove, canCancel, onApprove, onPay, onCancel, working, onOpenPayslip }: {
  run: RunRow; onBack: () => void; canManage: boolean; canApprove: boolean; canCancel: boolean
  onApprove: (r: RunRow) => void; onPay: (r: RunRow) => void; onCancel: (r: RunRow) => void; working: boolean
  onOpenPayslip: (runId: string, payslipId: string) => void
}) {
  const [pendingAction, setPendingAction] = useState<PendingAction | null>(null)
  const [emailBusy, setEmailBusy] = useState(false)
  const { data, loading, error, refresh } = useApi<{
    run: RunRow
    payslips: Array<{ id: string; gross: number; totalEarnings: number; totalDeductions: number; netPay: number; employee: { id: string; firstName: string; lastName: string; employeeCode: string; department: { name: string } | null }; earnings: Array<{ name: string; amount: number }>; deductions: Array<{ name: string; amount: number }>; taxBreakup: Record<string, Record<string, unknown>> }>
  }>(`/api/v1/tenant/payroll/runs/${run.id}`, [run.id])

  const columns: Column<NonNullable<typeof data>["payslips"][number]>[] = [
    { key: "emp", header: "Employee", sortValue: (p) => p.employee.employeeCode, render: (p) => <div><p className="font-medium">{p.employee.firstName} {p.employee.lastName}</p><p className="text-xs text-muted-foreground">{p.employee.employeeCode}{p.employee.department ? ` · ${p.employee.department.name}` : ""}</p></div> },
    { key: "days", header: "Days", hideOnMobile: true, sortValue: (p) => Number(p.taxBreakup?.lopDays ?? 0), render: (p) => {
      const lop = Number(p.taxBreakup?.lopDays ?? 0)
      const dim = Number(p.taxBreakup?.daysInPeriod ?? 0)
      if (!dim) return <span className="text-muted-foreground/50">—</span>
      return lop > 0 ? <span className="tabular-nums text-amber-700" title={`${lop} LOP days`}>{dim - lop}/{dim}</span> : <span className="tabular-nums text-muted-foreground">{dim}/{dim}</span>
    } },
    { key: "gross", header: "Gross", sortValue: (p) => p.gross, render: (p) => <span className="tabular-nums">{money(p.gross)}</span> },
    { key: "ded", header: "Deductions", hideOnMobile: true, render: (p) => <span className="tabular-nums text-rose-600">{money(p.totalDeductions)}</span> },
    { key: "net", header: "Net pay", sortValue: (p) => p.netPay, render: (p) => <span className="font-medium tabular-nums">{money(p.netPay)}</span> },
    { key: "view", header: "", render: () => <span className="text-xs font-medium text-primary">Payslip →</span>, className: "text-right" },
  ]

  const stamps = collectRuleStamps(data?.payslips || [])
  const lopCount = (data?.payslips || []).filter((p) => Number(p.taxBreakup?.lopDays ?? 0) > 0).length

  return (
    <div className="space-y-5">
      <Button variant="ghost" size="sm" onClick={onBack} className="-ml-2 text-muted-foreground hover:text-foreground">
        <ArrowLeft className="mr-1.5 h-4 w-4" aria-hidden />All payroll runs
      </Button>
      <PageHeader
        title={`Payroll — ${periodLabel(run.period)}`}
        description="Run details, payslips and statutory export worksheets."
        breadcrumbs={["Money", "Payroll", periodLabel(run.period)]}
      />
      {error ? (
        <ErrorState message={error} onRetry={refresh} />
      ) : loading || !data ? (
        <LoadingRows rows={6} />
      ) : (
        <div className="space-y-4">
          <RunDetailBody
            data={data}
            columns={columns}
            stamps={stamps}
            lopCount={lopCount}
            canApprove={canApprove}
            canCancel={canCancel}
            onApprove={onApprove}
            onPay={onPay}
            onCancel={onCancel}
            working={working}
            emailBusy={emailBusy}
            setEmailBusy={setEmailBusy}
            setPendingAction={setPendingAction}
            onSelectPayslip={(pid) => onOpenPayslip(run.id, pid)}
            pageSize={20}
          />
        </div>
      )}
      <RunActionConfirm pendingAction={pendingAction} setPendingAction={setPendingAction} working={working} />
    </div>
  )
}

interface RuleStamp { key: string; version: number; effectiveFrom: string }

/** Every distinct rule stamp across all payslips, in first-seen order. */
function collectRuleStamps<T extends { taxBreakup: Record<string, Record<string, unknown>> }>(payslips: T[]): RuleStamp[] {
  const seen = new Set<string>()
  const stamps: RuleStamp[] = []
  for (const p of payslips) {
    const rules = (p.taxBreakup?.rules ?? {}) as Record<string, { version: number; effectiveFrom: string }>
    for (const [key, rule] of Object.entries(rules)) {
      if (!rule?.effectiveFrom) continue
      const id = `${key}|${rule.version}|${rule.effectiveFrom}`
      if (seen.has(id)) continue
      seen.add(id)
      stamps.push({ key, version: rule.version, effectiveFrom: rule.effectiveFrom })
    }
  }
  return stamps
}

function RunDetailBody<T extends { id: string; employee: { firstName: string; lastName: string; employeeCode: string } }>({
  data, columns, stamps, lopCount, canApprove, canCancel, onApprove, onPay, onCancel, working, emailBusy, setEmailBusy, setPendingAction, onSelectPayslip, pageSize,
}: {
  data: { run: RunRow; payslips: T[] }
  columns: Column<T>[]
  stamps: RuleStamp[]
  lopCount: number
  canApprove: boolean
  canCancel: boolean
  onApprove: (r: RunRow) => void
  onPay: (r: RunRow) => void
  onCancel: (r: RunRow) => void
  working: boolean
  emailBusy: boolean
  setEmailBusy: (v: boolean) => void
  setPendingAction: (v: PendingAction | null) => void
  onSelectPayslip: (id: string) => void
  pageSize: number
}) {
  return (
    <>
      <div className="flex flex-wrap items-center gap-2">
        <StatusBadge status={data.run.status} />
        <span className="text-sm text-muted-foreground">{data.run.employeeCount} employees · net {money(data.run.totalNet)}</span>
        {data.run.processedBy && <span className="text-xs text-muted-foreground">processed by {data.run.processedBy}</span>}
        {data.run.approvedBy && <span className="text-xs text-muted-foreground">approved by {data.run.approvedBy}</span>}
      </div>
      {stamps.length > 0 && (
        <p className="rounded-md bg-muted/50 px-3 py-2 text-[11px] leading-relaxed text-muted-foreground ring-1 ring-inset ring-border">
          Rule set applied: {stamps.map((s) => `${s.key} v${s.version} — effective ${fmtEffective(s.effectiveFrom)}`).join(" · ")}
          {lopCount > 0 && ` — ${lopCount} payslip${lopCount > 1 ? "s" : ""} prorated for LOP / joining`}
        </p>
      )}
      <div className="flex flex-wrap gap-2 py-1">
        {canApprove && data.run.status === "DRAFT" && (
          <Button size="sm" disabled={working} onClick={() => setPendingAction({ title: "Approve payroll run?", desc: `Approve the ${periodLabel(data.run.period)} run for ${data.run.employeeCount} employees?`, run: onApprove, runRow: data.run })}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Approve run</Button>
        )}
        {canApprove && data.run.status === "APPROVED" && (
          <Button size="sm" disabled={working} onClick={() => setPendingAction({ title: "Mark payroll as paid?", desc: `This publishes payslips for ${data.run.employeeCount} employees. Confirm only after the bank payout is complete.`, run: onPay, runRow: data.run })}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Mark paid & publish payslips</Button>
        )}
        {canCancel && (data.run.status === "DRAFT" || data.run.status === "APPROVED") && (
          <Button size="sm" variant="outline" className="border-rose-200 text-rose-600 hover:bg-rose-50" disabled={working} onClick={() => setPendingAction({ title: "Cancel payroll run?", desc: `Cancel the ${periodLabel(data.run.period)} run? Unpublished payslips for ${data.run.employeeCount} employees will be deleted. This cannot be undone.`, run: onCancel, runRow: data.run })}>Cancel run</Button>
        )}
        {data.run.status === "PAID" && <p className="rounded-md bg-emerald-50 px-3 py-1.5 text-xs text-emerald-800 ring-1 ring-inset ring-emerald-600/20">Paid — payslips are visible to employees in self-service.</p>}
      </div>
      {data.run.status !== "CANCELLED" && (
        <div className="flex flex-wrap items-center gap-2 rounded-md bg-muted/50 px-3 py-2 text-xs ring-1 ring-inset ring-border">
          <span className="font-medium text-foreground">Preview worksheets</span>
          <span className="text-muted-foreground">— internal exports, not official statutory filings</span>
          {([["ecr", "EPF ECR"], ["esi", "ESI"], ["bank", "Bank transfer"], ["tds", "TDS (24Q)"]] as const).map(([type, label]) => (
            <button key={type} type="button" title="Preview worksheet — verify against the official portal format before any submission" onClick={() => downloadViaApi(`/api/v1/tenant/payroll/runs/${data.run.id}/export?type=${type}`, `payroll-${data.run.period}-${type}-preview`).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Export failed"))} className="rounded border border-border bg-card px-2 py-1 font-medium text-primary hover:bg-primary/10">
              {label}
            </button>
          ))}
          {(data.run.status === "APPROVED" || data.run.status === "PAID") && (
            <button type="button" onClick={() => downloadViaApi(`/api/v1/tenant/payroll/runs/${data.run.id}/payslips/export`, `payslips-${data.run.period}.zip`).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Export failed"))} className="rounded border border-border bg-card px-2 py-1 font-medium text-primary hover:bg-primary/10">
              All payslips (ZIP)
            </button>
          )}
          {data.run.status === "PAID" && (
            <button type="button" disabled={emailBusy} onClick={async () => { setEmailBusy(true); try { const res = await mutate<{ message?: string }>(`/api/v1/tenant/payroll/runs/${data.run.id}/payslips/email`, "POST", {}); toast.success(res?.message || "Emails queued") } catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Email failed") } finally { setEmailBusy(false) }} } className="rounded border border-border bg-card px-2 py-1 font-medium text-primary hover:bg-primary/10">
              {emailBusy ? "Sending…" : "Email all payslips"}
            </button>
          )}
        </div>
      )}
      <DataTable columns={columns} rows={data.payslips} pageSize={pageSize} onRowClick={(p) => onSelectPayslip(p.id)}
        searchKeys={(p) => `${p.employee.firstName} ${p.employee.lastName} ${p.employee.employeeCode}`} />
    </>
  )
}

function RunActionConfirm({ pendingAction, setPendingAction, working }: { pendingAction: PendingAction | null; setPendingAction: (v: PendingAction | null) => void; working: boolean }) {
  return (
    <ConfirmDialog
      open={!!pendingAction}
      onOpenChange={(v) => { if (!v) setPendingAction(null) }}
      title={pendingAction?.title || ""}
      description={pendingAction?.desc}
      confirmLabel={pendingAction?.title.includes("Cancel") ? "Cancel run" : pendingAction?.title.includes("Approve") ? "Approve" : "Mark paid"}
      destructive={pendingAction?.title.includes("Cancel")}
      loading={working}
      onConfirm={() => {
        if (!pendingAction) return
        const action = pendingAction
        setPendingAction(null)
        void action.run(action.runRow)
      }}
    />
  )
}

interface RunWarnings {
  missingAttendance?: Array<{ employeeCode?: string; name?: string } | string>
  failed?: Array<{ employeeCode?: string; name?: string; reason?: string; error?: string } | string>
  exitedWithoutExitDate?: Array<{ employeeCode?: string; name?: string } | string>
  missingRuleKeys?: string[]
}

export function CreateRunDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [period, setPeriod] = useState(() => localDateInput().slice(0, 7))
  const [note, setNote] = useState("")
  const [confirmMissing, setConfirmMissing] = useState(false)
  const [working, setWorking] = useState(false)
  const [warnings, setWarnings] = useState<RunWarnings | null>(null)

  const submit = async () => {
    setWorking(true)
    setWarnings(null)
    try {
      const res = await mutate<{ message: string; warnings?: RunWarnings }>("/api/v1/tenant/payroll/runs", "POST", { period, note: note || undefined, confirmMissingAttendance: confirmMissing })
      const w = res.warnings
      const hasWarnings = Boolean(
        w && ((w.failed && w.failed.length > 0) || (w.missingAttendance && w.missingAttendance.length > 0) || (w.exitedWithoutExitDate && w.exitedWithoutExitDate.length > 0) || (w.missingRuleKeys && w.missingRuleKeys.length > 0)),
      )
      onDone()
      if (hasWarnings && w) {
        toast.warning(res.message)
        setWarnings(w)
      } else {
        toast.success(res.message)
        onOpenChange(false)
      }
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={(v) => { if (!v) setWarnings(null); onOpenChange(v) }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Create payroll run</DialogTitle>
          <DialogDescription>Process payroll for a calendar month using the statutory rules in force for that period.</DialogDescription>
        </DialogHeader>
        <DialogBody className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label htmlFor="run-period">Period (month)</Label><Input id="run-period" type="month" value={period} onChange={(e) => setPeriod(e.target.value)} className="border-border" /></div>
          <div className="space-y-1"><Label htmlFor="run-note">Note</Label><Input id="run-note" value={note} onChange={(e) => setNote(e.target.value)} className="border-border" placeholder="Optional" /></div>
          <label className="flex items-start gap-2.5 rounded-md bg-amber-50 px-3 py-2.5 text-xs text-amber-900 ring-1 ring-inset ring-amber-200">
            <input type="checkbox" checked={confirmMissing} onChange={(e) => setConfirmMissing(e.target.checked)} className="mt-0.5 h-3.5 w-3.5 accent-amber-700" />
            <span>Process employees even if they have <strong>no attendance</strong> recorded for this month. Leave unticked to stop and record attendance first.</span>
          </label>
          {warnings && (
            <div role="alert" className="space-y-1.5 rounded-md border border-amber-300 bg-amber-50 p-3 text-xs text-amber-950">
              <p className="font-semibold">Run created with warnings:</p>
              {warnings.failed && warnings.failed.length > 0 && (
                <p><strong>{warnings.failed.length} skipped/failed:</strong> {warnings.failed.slice(0, 5).map((f) => typeof f === "string" ? f : `${f.name || f.employeeCode || "Employee"} (${f.reason || f.error || "failed"})`).join(", ")}{warnings.failed.length > 5 ? ` +${warnings.failed.length - 5} more` : ""}</p>
              )}
              {warnings.missingAttendance && warnings.missingAttendance.length > 0 && (
                <p><strong>{warnings.missingAttendance.length} missing attendance:</strong> processed with full-month assumption.</p>
              )}
              {warnings.exitedWithoutExitDate && warnings.exitedWithoutExitDate.length > 0 && (
                <p><strong>{warnings.exitedWithoutExitDate.length} exited without exit date.</strong></p>
              )}
              {warnings.missingRuleKeys && warnings.missingRuleKeys.length > 0 && (
                <p><strong>Missing rule keys:</strong> {warnings.missingRuleKeys.join(", ")}</p>
              )}
            </div>
          )}
          <p className="text-xs leading-relaxed text-muted-foreground">
            Payslips are computed from each employee&apos;s active salary structure with the statutory rules <strong className="font-medium text-foreground">in force for that month</strong>. Absent days and half-days reduce pay (LOP), and mid-month joinings prorate automatically. Approval is a separate step (separation of duties).
          </p>
        </DialogBody>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>{warnings ? "Close" : "Cancel"}</Button>
          {!warnings && <Button onClick={submit} disabled={working}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Process run</Button>}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
