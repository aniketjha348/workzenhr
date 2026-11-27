"use client"
// Payroll - runs, salary structures, versioned statutory rules, payslip view
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { money, periodLabel } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, ConfirmDialog, EmptyState, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Wallet, Plus, ChevronRight } from "lucide-react"
import { StatutoryRulesPanel } from "./tenant-payroll/rule-panel"
import { RunDetailView, CreateRunDialog } from "./tenant-payroll/run-dialog"
import { StructureDialog } from "./tenant-payroll/structure-dialog"
import { RuleDialog } from "./tenant-payroll/rule-dialog"
import type { RuleRow, RunRow } from "./tenant-payroll/types"

export { PayslipViewPage } from "./tenant-payroll/payslip-view"

export function PayrollPage({ role, employeeId, onOpenPayslip }: { role: string; employeeId: string | null; onOpenPayslip: (runId: string, payslipId: string) => void }) {
  const isEmployee = role === "EMPLOYEE"
  const canManage = role === "OWNER" || role === "PAYROLL_ADMIN"
  const canApprove = role === "OWNER" || role === "HR_ADMIN"
  // Matches the server: cancel is destructive (deletes unpublished payslips)
  // and is limited to payroll staff / approvers.
  const canCancel = role === "OWNER" || role === "HR_ADMIN" || role === "PAYROLL_ADMIN"

  const { data: runs, loading, error, refresh } = useApi<{ runs: RunRow[] }>(isEmployee ? null : "/api/v1/tenant/payroll/runs")
  const { data: structures, refresh: refreshStructures } = useApi<{ structures: Array<{ id: string; employeeId: string; effectiveFrom: string; grossMonthly: number; basicPercent: number; hraPercent: number; components: Array<{ name: string; type: string; amount: number }>; employee: { firstName: string; lastName: string; employeeCode: string; department: { name: string } | null } }> }>(canManage ? "/api/v1/tenant/payroll/structures" : null)
  const { data: rules, refresh: refreshRules } = useApi<{ rules: RuleRow[] }>(isEmployee ? null : "/api/v1/tenant/payroll/rules")

  // employee payslips (ESS scope)
  const { data: myPayslips } = useApi<{ payslips: Array<{ id: string; payrollRunId: string; netPay: number; payrollRun: { period: string; status: string } }> }>(isEmployee ? "/api/v1/tenant/ess" : null)

  const [runDetail, setRunDetail] = useState<RunRow | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [structureOpen, setStructureOpen] = useState(false)
  const [ruleEdit, setRuleEdit] = useState<{ key: string; name: string; config: Record<string, unknown> } | null>(null)
  const [confirm, setConfirm] = useState<{ title: string; desc: string; run: () => Promise<void> } | null>(null)
  const [pendingAction, setPendingAction] = useState<{ title: string; desc: string; run: (r: RunRow) => Promise<void>; runRow: RunRow } | null>(null)
  const [working, setWorking] = useState(false)

  if (isEmployee) {
    return (
      <div className="space-y-5">
        <PageHeader title="My payslips" description="Payslips published by your organization after payroll approval." breadcrumbs={["Money", "Payroll"]} />
        {myPayslips && myPayslips.payslips.length > 0 ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {myPayslips.payslips.map((p) => (
              <button key={p.id} onClick={() => onOpenPayslip(p.payrollRunId, p.id)} className="group rounded-lg border border-stone-200 bg-white p-4 text-left transition-colors hover:border-emerald-400">
                <div className="flex items-center justify-between">
                  <p className="text-sm font-medium">{periodLabel(p.payrollRun.period)}</p>
                  <ChevronRight className="h-4 w-4 text-stone-300 group-hover:text-emerald-600" />
                </div>
                <p className="mt-2 text-xl font-semibold tabular-nums">{money(p.netPay)}</p>
                <div className="mt-1"><StatusPill status={p.payrollRun.status} /></div>
              </button>
            ))}
          </div>
        ) : <EmptyState title="No payslips yet" description="Payslips appear here once your organization approves and publishes payroll." icon={<Wallet className="h-5 w-5" />} />}
      </div>
    )
  }

  const approveRun = async (r: RunRow) => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/payroll/runs/${r.id}`, "PATCH", { action: "approve" })
      toast.success(res.message)
      setRunDetail(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const cancelRun = async (r: RunRow) => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/payroll/runs/${r.id}`, "PATCH", { action: "cancel" })
      toast.success(res.message)
      setRunDetail(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const payRun = async (r: RunRow) => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/payroll/runs/${r.id}`, "PATCH", { action: "pay" })
      toast.success(res.message)
      setRunDetail(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const columns: Column<RunRow>[] = [
    { key: "period", header: "Period", sortValue: (r) => r.period, render: (r) => <span className="font-medium">{periodLabel(r.period)}</span> },
    { key: "status", header: "Status", sortValue: (r) => r.status, render: (r) => <StatusBadge status={r.status} /> },
    { key: "employees", header: "Employees", sortValue: (r) => r.employeeCount, render: (r) => <span className="tabular-nums">{r.employeeCount}</span> },
    { key: "gross", header: "Gross", sortValue: (r) => r.totalGross, render: (r) => <span className="tabular-nums">{money(r.totalGross)}</span> },
    { key: "ded", header: "Deductions", sortValue: (r) => r.totalDeductions, hideOnMobile: true, render: (r) => <span className="tabular-nums text-rose-600">{money(r.totalDeductions)}</span> },
    { key: "net", header: "Net payout", sortValue: (r) => r.totalNet, render: (r) => <span className="font-medium tabular-nums">{money(r.totalNet)}</span> },
    { key: "open", header: "", render: () => <span className="text-xs font-medium text-emerald-700">Open →</span>, className: "text-right" },
  ]

  const ruleCount = new Set((rules?.rules || []).map((r) => r.key)).size

  if (runDetail) {
    return (
      <RunDetailView
        run={runDetail}
        onBack={() => setRunDetail(null)}
        canManage={canManage}
        canApprove={canApprove}
        canCancel={canCancel}
        onApprove={approveRun}
        onPay={payRun}
        onCancel={cancelRun}
        working={working}
        onOpenPayslip={onOpenPayslip}
      />
    )
  }

  return (
    <div className="space-y-5">
      <PageHeader
        title="Payroll"
        description="Runs, salary structures and versioned statutory rules (EPF / ESIC / PT / TDS / gratuity / LWF)."
        breadcrumbs={["Money", "Payroll"]}
        actions={canManage && <div className="flex gap-2">
          <Button variant="outline" size="sm" className="border-border" onClick={() => setStructureOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Salary structure</Button>
          <Button size="sm" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New payroll run</Button>
        </div>}
      />

      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Runs" value={runs?.runs.length || 0} icon={<Wallet className="h-5 w-5" />} />
        <StatCard label="Salary structures" value={structures?.structures.length ?? "—"} />
        <StatCard label="Statutory rule sets" value={ruleCount || "—"} sub="versioned · effective-dated" />
        <StatCard label="Paid out (all runs)" value={money((runs?.runs || []).filter((r) => r.status === "PAID").reduce((s, r) => s + r.totalNet, 0))} tone="positive" />
      </div>

      <DataTable columns={columns} rows={runs?.runs || []} loading={loading} error={error} onRetry={refresh} onRowClick={setRunDetail} pageSize={10}
        searchKeys={(r) => `${r.period} ${r.status}`} emptyTitle="No payroll runs" emptyDescription="Create your first run — payslips are computed from salary structures, attendance-based LOP and the statutory rules in force for that month."
        emptyAction={canManage ? <Button size="sm" onClick={() => setCreateOpen(true)}>New payroll run</Button> : undefined} />

      {/* statutory rules — versioned configuration */}
      <StatutoryRulesPanel rules={rules?.rules || []} loading={!rules} canManage={canManage} onEdit={(key, name, config) => setRuleEdit({ key, name, config })} />

      {/* create run */}
      <CreateRunDialog open={createOpen} onOpenChange={setCreateOpen} onDone={refresh} />

      {/* structure create */}
      <StructureDialog open={structureOpen} onOpenChange={setStructureOpen} onDone={refreshStructures} />

      {/* rule editor */}
      <RuleDialog edit={ruleEdit} onOpenChange={(v) => !v && setRuleEdit(null)} onDone={refreshRules} />

      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} loading={working} onConfirm={async () => { if (confirm) { setWorking(true); await confirm.run(); setWorking(false); setConfirm(null) } }} />

      <ConfirmDialog
        open={!!pendingAction}
        onOpenChange={(v) => !v && setPendingAction(null)}
        title={pendingAction?.title || ""}
        description={pendingAction?.desc}
        confirmLabel="Confirm"
        loading={working}
        onConfirm={async () => { if (pendingAction) { setWorking(true); await pendingAction.run(pendingAction.runRow); setWorking(false); setPendingAction(null) } }}
      />
    </div>
  )
}
