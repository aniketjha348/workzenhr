"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { money, periodLabel, localDateInput } from "@/lib/client/format"
import { LoadingRows, ErrorState, StatusBadge, DataTable, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { Loader2 } from "lucide-react"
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

  // rule versions applied to this run (stamped into every payslip)
  const stamps = (data?.payslips?.[0]?.taxBreakup?.rules) as Record<string, { version: number; effectiveFrom: string }> | undefined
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
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={data.run.status} />
              <span className="text-sm text-stone-500">{data.run.employeeCount} employees · net {money(data.run.totalNet)}</span>
              {data.run.processedBy && <span className="text-xs text-stone-400">processed by {data.run.processedBy}</span>}
              {data.run.approvedBy && <span className="text-xs text-stone-400">approved by {data.run.approvedBy}</span>}
            </div>
            {stamps && (
              <p className="rounded-md bg-stone-50 px-3 py-2 text-[11px] leading-relaxed text-stone-500 ring-1 ring-inset ring-stone-200">
                Rule set applied: {Object.entries(stamps).map(([k, s]) => `${k} v${s.version}`).join(" · ")}{Object.values(stamps).length > 0 && `, effective ${fmtEffective(Object.values(stamps)[0].effectiveFrom)}`}
                {lopCount > 0 && ` — ${lopCount} payslip${lopCount > 1 ? "s" : ""} prorated for LOP / joining`}
              </p>
            )}
            <div className="flex flex-wrap gap-2 py-1">
              {canApprove && data.run.status === "DRAFT" && (
                <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" disabled={working} onClick={() => setPendingAction({ title: "Approve payroll run?", desc: `Approve the ${periodLabel(data.run.period)} run for ${data.run.employeeCount} employees?`, run: onApprove, runRow: data.run })}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Approve run</Button>
              )}
              {canApprove && data.run.status === "APPROVED" && (
                <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" disabled={working} onClick={() => setPendingAction({ title: "Mark payroll as paid?", desc: `This publishes payslips for ${data.run.employeeCount} employees. Confirm only after the bank payout is complete.`, run: onPay, runRow: data.run })}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Mark paid & publish payslips</Button>
              )}
              {canCancel && (data.run.status === "DRAFT" || data.run.status === "APPROVED") && (
                <Button size="sm" variant="outline" className="border-rose-200 text-rose-600 hover:bg-rose-50" disabled={working} onClick={() => setPendingAction({ title: "Cancel payroll run?", desc: `Cancel the ${periodLabel(data.run.period)} run? Unpublished payslips for ${data.run.employeeCount} employees will be deleted. This cannot be undone.`, run: onCancel, runRow: data.run })}>Cancel run</Button>
              )}
              {data.run.status === "PAID" && <p className="rounded-md bg-emerald-50 px-3 py-1.5 text-xs text-emerald-800 ring-1 ring-inset ring-emerald-600/20">Paid — payslips are visible to employees in self-service.</p>}
            </div>
            {data.run.status !== "CANCELLED" && (
              <div className="flex flex-wrap items-center gap-2 rounded-md bg-stone-50 px-3 py-2 text-xs ring-1 ring-inset ring-stone-200">
                <span className="font-medium text-stone-600">Preview worksheets</span>
                <span className="text-stone-400">— internal exports, not official statutory filings</span>
                {([["ecr", "EPF ECR"], ["esi", "ESI"], ["bank", "Bank transfer"], ["tds", "TDS (24Q)"]] as const).map(([type, label]) => (
                  <button key={type} type="button" title="Preview worksheet — verify against the official portal format before any submission" onClick={() => downloadViaApi(`/api/v1/tenant/payroll/runs/${data.run.id}/export?type=${type}`, `payroll-${data.run.period}-${type}-preview`).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Export failed"))} className="rounded border border-stone-200 bg-white px-2 py-1 font-medium text-emerald-800 hover:bg-emerald-50">
                    {label}
                  </button>
                ))}
                {(data.run.status === "APPROVED" || data.run.status === "PAID") && (
                  <button type="button" onClick={() => downloadViaApi(`/api/v1/tenant/payroll/runs/${data.run.id}/payslips/export`, `payslips-${data.run.period}.zip`).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Export failed"))} className="rounded border border-stone-200 bg-white px-2 py-1 font-medium text-emerald-800 hover:bg-emerald-50">
                    All payslips (ZIP)
                  </button>
                )}
                {data.run.status === "PAID" && (
                  <button type="button" disabled={emailBusy} onClick={async () => { setEmailBusy(true); try { const res = await mutate<{ message?: string }>(`/api/v1/tenant/payroll/runs/${data.run.id}/payslips/email`, "POST", {}); toast.success(res?.message || "Emails queued") } catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Email failed") } finally { setEmailBusy(false) }} } className="rounded border border-stone-200 bg-white px-2 py-1 font-medium text-emerald-800 hover:bg-emerald-50">
                    {emailBusy ? "Sending…" : "Email all payslips"}
                  </button>
                )}
              </div>
            )}
            <DataTable columns={columns} rows={data.payslips} pageSize={8} onRowClick={(p) => { onOpenChange(false); onOpenPayslip(run.id, p.id) }}
              searchKeys={(p) => `${p.employee.firstName} ${p.employee.lastName} ${p.employee.employeeCode}`} />
          </DialogBody>
        ))}
      </DialogContent>
    </Dialog>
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
    </>
  )
}

export function CreateRunDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [period, setPeriod] = useState(() => localDateInput().slice(0, 7))
  const [note, setNote] = useState("")
  const [confirmMissing, setConfirmMissing] = useState(false)
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/runs", "POST", { period, note: note || undefined, confirmMissingAttendance: confirmMissing })
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Create payroll run</DialogTitle>
          <DialogDescription>Process payroll for a calendar month using the statutory rules in force for that period.</DialogDescription>
        </DialogHeader>
        <DialogBody className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label htmlFor="run-period">Period (month)</Label><Input id="run-period" type="month" value={period} onChange={(e) => setPeriod(e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="run-note">Note</Label><Input id="run-note" value={note} onChange={(e) => setNote(e.target.value)} className="border-stone-200" placeholder="Optional" /></div>
          <label className="flex items-start gap-2.5 rounded-md bg-amber-50 px-3 py-2.5 text-xs text-amber-900 ring-1 ring-inset ring-amber-200">
            <input type="checkbox" checked={confirmMissing} onChange={(e) => setConfirmMissing(e.target.checked)} className="mt-0.5 h-3.5 w-3.5 accent-amber-700" />
            <span>Process employees even if they have <strong>no attendance</strong> recorded for this month. Leave unticked to stop and record attendance first.</span>
          </label>
          <p className="text-xs leading-relaxed text-stone-400">
            Payslips are computed from each employee&apos;s active salary structure with the statutory rules <strong className="font-medium text-stone-600">in force for that month</strong>. Absent days and half-days reduce pay (LOP), and mid-month joinings prorate automatically. Approval is a separate step (separation of duties).
          </p>
        </DialogBody>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Process run</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
