"use client"
// Payroll — runs, salary structures, versioned statutory rules, payslip view
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, money, periodLabel } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, ConfirmDialog, EmptyState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Wallet, Plus, Loader2, Printer, ArrowLeft, FileText, Landmark, ChevronRight, History } from "lucide-react"

interface RuleRow { id: string; key: string; name: string; version: number; effectiveFrom: string; config: Record<string, unknown> }
interface RunRow { id: string; period: string; status: string; employeeCount: number; totalGross: number; totalDeductions: number; totalNet: number; processedBy: string | null; approvedBy: string | null; processedAt: string | null; approvedAt: string | null; paidAt: string | null }

export function PayrollPage({ role, employeeId, onOpenPayslip }: { role: string; employeeId: string | null; onOpenPayslip: (runId: string, payslipId: string) => void }) {
  const isEmployee = role === "EMPLOYEE"
  const canManage = role === "OWNER" || role === "PAYROLL_ADMIN"
  const canApprove = role === "OWNER" || role === "HR_ADMIN"

  const { data: runs, loading, error, refresh } = useApi<{ runs: RunRow[] }>(isEmployee ? null : "/api/v1/tenant/payroll/runs")
  const { data: structures, refresh: refreshStructures } = useApi<{ structures: Array<{ id: string; employeeId: string; effectiveFrom: string; grossMonthly: number; basicPercent: number; hraPercent: number; components: Array<{ name: string; type: string; amount: number }>; employee: { firstName: string; lastName: string; employeeCode: string; department: { name: string } | null } }> }>(canManage ? "/api/v1/tenant/payroll/structures" : null)
  const { data: rules, refresh: refreshRules } = useApi<{ rules: RuleRow[] }>(isEmployee ? null : "/api/v1/tenant/payroll/rules")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }> }>(canManage ? "/api/v1/tenant/employees?pageSize=200" : null)

  // employee payslips (ESS scope)
  const { data: myPayslips } = useApi<{ payslips: Array<{ id: string; payrollRunId: string; netPay: number; payrollRun: { period: string; status: string } }> }>(isEmployee ? "/api/v1/tenant/ess" : null)

  const [runDetail, setRunDetail] = useState<RunRow | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [structureOpen, setStructureOpen] = useState(false)
  const [ruleEdit, setRuleEdit] = useState<{ key: string; name: string; config: Record<string, unknown> } | null>(null)
  const [confirm, setConfirm] = useState<{ title: string; desc: string; run: () => Promise<void> } | null>(null)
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

  return (
    <div className="space-y-5">
      <PageHeader
        title="Payroll"
        description="Runs, salary structures and versioned statutory rules (EPF / ESIC / PT / TDS / gratuity / LWF)."
        breadcrumbs={["Money", "Payroll"]}
        actions={canManage && <div className="flex gap-2">
          <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setStructureOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Salary structure</Button>
          <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New payroll run</Button>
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

      {/* run detail */}
      <RunDetailDialog run={runDetail} onOpenChange={(v) => !v && setRunDetail(null)} canManage={canManage} canApprove={canApprove}
        onApprove={approveRun} onPay={payRun} working={working} onOpenPayslip={onOpenPayslip} />

      {/* create run */}
      <CreateRunDialog open={createOpen} onOpenChange={setCreateOpen} onDone={refresh} />

      {/* structure create */}
      <StructureDialog open={structureOpen} onOpenChange={setStructureOpen} employees={empList?.employees || []} onDone={refreshStructures} />

      {/* rule editor */}
      <RuleDialog edit={ruleEdit} onOpenChange={(v) => !v && setRuleEdit(null)} onDone={refreshRules} />

      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} loading={working} onConfirm={async () => { if (confirm) { setWorking(true); await confirm.run(); setWorking(false); setConfirm(null) } }} />
    </div>
  )
}

// ---------------------------------------------------------------------------
// Statutory rules — grouped by key, latest version in force, history chips
// ---------------------------------------------------------------------------

function ruleSummaryLines(key: string, config: Record<string, unknown>): string[] {
  const num = (v: unknown, fallback = 0) => (typeof v === "number" ? v : fallback)
  const rs: string[] = []
  switch (key) {
    case "EPF":
      rs.push(`Employee ${num(config.employeeRate)}% of basic (wage ceiling ₹${num(config.wageCeiling).toLocaleString("en-IN")}/mo)`)
      rs.push(`Employer ${num(config.employerRate)}% — EPS ${num(config.epsRate)}% + EPF ${num(config.employerRate) - num(config.epsRate)}% + EDLI ${num(config.edliRate)}% + admin ${num(config.adminRate)}%`)
      break
    case "ESI":
      rs.push(`Employee ${num(config.employeeRate)}% · Employer ${num(config.employerRate)}% of wages`)
      rs.push(`Applies while monthly wages ≤ ₹${num(config.grossCeiling).toLocaleString("en-IN")}`)
      break
    case "PT":
      rs.push(`State: ${config.state ?? "—"} · slabs on monthly earned gross`)
      rs.push(`Annual cap ₹${num(config.annualCap).toLocaleString("en-IN")} (Art. 276)${config.februaryAmount ? ` · February ₹${num(config.februaryAmount)}` : ""}`)
      break
    case "TDS":
      rs.push(`${config.regime === "OLD" ? "Old" : "New"} regime · standard deduction ₹${num(config.standardDeduction).toLocaleString("en-IN")}`)
      rs.push(`§87A rebate up to ₹${num((config.rebate87A as Record<string, unknown>)?.maxIncome, 1200000).toLocaleString("en-IN")} taxable · cess ${num(config.cessRate)}%`)
      break
    case "GRATUITY":
      rs.push(`Provision ${num(config.rate)}% of basic (15/26 ÷ 12)`)
      rs.push("Employer cost line — not a deduction")
      break
    case "LWF":
      rs.push(config.enabled ? `Employee ₹${num(config.employeeAmount)} · Employer ₹${num(config.employerAmount)} (${String(config.frequency ?? "").toLowerCase().replace("_", "-")})` : "Not enabled — configure your state's schedule")
      rs.push("Labour Welfare Fund, state-specific")
      break
    default:
      rs.push("Custom rule")
  }
  return rs
}

function fmtEffective(iso: string): string {
  const [y, m, d] = iso.split("-")
  const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
  return `${d} ${months[Number(m) - 1]} ${y}`
}

function StatutoryRulesPanel({ rules, loading, canManage, onEdit }: { rules: RuleRow[]; loading: boolean; canManage: boolean; onEdit: (key: string, name: string, config: Record<string, unknown>) => void }) {
  const byKey = new Map<string, RuleRow[]>()
  for (const r of rules) {
    const list = byKey.get(r.key) || []
    list.push(r)
    byKey.set(r.key, list)
  }
  // latest version per key = max effectiveFrom, then max version
  const latest = (list: RuleRow[]) => list.slice().sort((a, b) => (b.effectiveFrom + b.version).localeCompare(a.effectiveFrom + a.version))[0]

  if (loading) return <div className="h-24 animate-pulse rounded-lg bg-stone-100" />

  return (
    <section aria-labelledby="statutory-rules-title" className="space-y-3">
      <div className="flex items-end justify-between gap-3">
        <div>
          <h2 id="statutory-rules-title" className="text-base font-semibold">Statutory rules</h2>
          <p className="mt-0.5 text-sm text-stone-500">Every payroll run resolves the rule versions <span className="text-stone-700">in force for that month</span> — compliance changes are new versions, never code changes.</p>
        </div>
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {Array.from(byKey.entries()).map(([key, list]) => {
          const cur = latest(list)
          const history = list.filter((r) => r !== cur)
          const inForce = new Date(cur.effectiveFrom) <= new Date()
          return (
            <div key={key} className="flex flex-col rounded-lg border border-stone-200 bg-white p-5">
              <div className="mb-2 flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Landmark className="h-4 w-4 text-stone-400" />
                  <h3 className="text-sm font-semibold">{cur.name}</h3>
                </div>
                <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${inForce ? "bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20" : "bg-amber-50 text-amber-800 ring-1 ring-inset ring-amber-600/25"}`}>
                  v{cur.version}{inForce ? " · in force" : " · future"}
                </span>
              </div>
              <ul className="mb-3 space-y-1 text-xs leading-relaxed text-stone-600">
                {ruleSummaryLines(key, cur.config).map((l) => <li key={l} className="flex gap-1.5"><span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-stone-300" />{l}</li>)}
              </ul>
              <div className="mt-auto space-y-2.5">
                <p className="text-[11px] text-stone-400">Effective {fmtEffective(cur.effectiveFrom)}</p>
                {history.length > 0 && (
                  <p className="flex items-center gap-1.5 text-[11px] text-stone-400"><History className="h-3 w-3" />{history.map((h) => `v${h.version} effective ${fmtEffective(h.effectiveFrom)}`).join(" · ")}</p>
                )}
                {canManage && (
                  <button onClick={() => onEdit(cur.key, cur.name, cur.config)} className="text-xs font-medium text-emerald-700 underline-offset-2 hover:underline">
                    Edit configuration →
                  </button>
                )}
              </div>
            </div>
          )
        })}
      </div>
    </section>
  )
}

function RunDetailDialog({ run, onOpenChange, canManage, canApprove, onApprove, onPay, working, onOpenPayslip }: {
  run: RunRow | null; onOpenChange: (v: boolean) => void; canManage: boolean; canApprove: boolean
  onApprove: (r: RunRow) => void; onPay: (r: RunRow) => void; working: boolean
  onOpenPayslip: (runId: string, payslipId: string) => void
}) {
  const { data, loading, error } = useApi<{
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
    <Dialog open={!!run} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
        {run && data && (
          <>
            <DialogHeader>
              <DialogTitle>Payroll — {periodLabel(run.period)}</DialogTitle>
            </DialogHeader>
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
                <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" disabled={working} onClick={() => onApprove(data.run)}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Approve run</Button>
              )}
              {canApprove && data.run.status === "APPROVED" && (
                <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" disabled={working} onClick={() => onPay(data.run)}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Mark paid & publish payslips</Button>
              )}
              {data.run.status === "PAID" && <p className="rounded-md bg-emerald-50 px-3 py-1.5 text-xs text-emerald-800 ring-1 ring-inset ring-emerald-600/20">Paid — payslips are visible to employees in self-service.</p>}
            </div>
            {loading ? <LoadingRows rows={5} /> : error ? <EmptyState title={error} /> : (
              <DataTable columns={columns} rows={data.payslips} pageSize={8} onRowClick={(p) => { onOpenChange(false); onOpenPayslip(run.id, p.id) }}
                searchKeys={(p) => `${p.employee.firstName} ${p.employee.lastName} ${p.employee.employeeCode}`} />
            )}
          </>
        )}
      </DialogContent>
    </Dialog>
  )
}

function CreateRunDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [period, setPeriod] = useState(() => new Date().toISOString().slice(0, 7))
  const [note, setNote] = useState("")
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/runs", "POST", { period, note: note || undefined })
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
        <DialogHeader><DialogTitle>Create payroll run</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label>Period (month)</Label><Input type="month" value={period} onChange={(e) => setPeriod(e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Note</Label><Input value={note} onChange={(e) => setNote(e.target.value)} className="border-stone-200" placeholder="Optional" /></div>
          <p className="text-xs leading-relaxed text-stone-400">
            Payslips are computed from each employee&apos;s active salary structure with the statutory rules <strong className="font-medium text-stone-600">in force for that month</strong>. Absent days and half-days reduce pay (LOP), and mid-month joinings prorate automatically. Approval is a separate step (separation of duties).
          </p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Process run</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function StructureDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", grossMonthly: "", basicPercent: "50", hraPercent: "20", effectiveFrom: new Date().toISOString().slice(0, 10), note: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/structures", "POST", {
        employeeId: form.employeeId, grossMonthly: parseInt(form.grossMonthly) || 0,
        basicPercent: parseInt(form.basicPercent) || 50, hraPercent: parseInt(form.hraPercent) || 20,
        effectiveFrom: form.effectiveFrom, note: form.note || undefined, components: [],
      })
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
        <DialogHeader><DialogTitle>New salary structure</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Employee</Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select employee" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName} ({e.employeeCode})</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1"><Label>Gross ₹/mo</Label><Input type="number" value={form.grossMonthly} onChange={(e) => setForm((f) => ({ ...f, grossMonthly: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Basic %</Label><Input type="number" value={form.basicPercent} onChange={(e) => setForm((f) => ({ ...f, basicPercent: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>HRA %</Label><Input type="number" value={form.hraPercent} onChange={(e) => setForm((f) => ({ ...f, hraPercent: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Effective from</Label><Input type="date" value={form.effectiveFrom} onChange={(e) => setForm((f) => ({ ...f, effectiveFrom: e.target.value }))} className="border-stone-200" /></div>
          <p className="text-xs text-stone-400">Conveyance (₹1,600) and medical (₹1,250) allowances are added automatically; the remainder becomes Special Allowance. Creating a new structure deactivates the previous one.</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId || !form.grossMonthly} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save structure</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function RuleDialog({ edit, onOpenChange, onDone }: { edit: { key: string; name: string; config: Record<string, unknown> } | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [configText, setConfigText] = useState("")
  const [effectiveFrom, setEffectiveFrom] = useState(new Date().toISOString().slice(0, 10))
  const [working, setWorking] = useState(false)
  const [lastKey, setLastKey] = useState<string | null>(null)
  if (edit && edit.key !== lastKey) {
    setLastKey(edit.key)
    setConfigText(JSON.stringify(edit.config, null, 2))
  }
  if (!edit) return null

  const save = async () => {
    setWorking(true)
    try {
      const config = JSON.parse(configText)
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/rules", "POST", { key: edit.key, name: edit.name, config, effectiveFrom })
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      if (e instanceof ApiClientError) toast.error(e.message)
      else if (e instanceof SyntaxError) toast.error("Invalid JSON in configuration")
      else toast.error("Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2"><Landmark className="h-4 w-4 text-emerald-700" />Edit {edit.name} rules</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          <p className="text-xs leading-relaxed text-stone-500">Saving creates a <strong>new version</strong> effective from the chosen date — older versions stay as history and runs keep using the set that was in force for their month. Rates are never hardcoded in the engine. Get a payroll compliance review before production use.</p>
          <div className="space-y-1"><Label>Configuration (JSON)</Label>
            <textarea value={configText} onChange={(e) => setConfigText(e.target.value)} rows={10}
              className="w-full rounded-md border border-stone-200 bg-stone-50 p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600" />
          </div>
          <div className="space-y-1"><Label>Effective from</Label><Input type="date" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={save} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save version</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- Payslip view (printable) ----------------
interface PayslipData {
  payslip: {
    id: string; gross: number; totalEarnings: number; totalDeductions: number; netPay: number
    earnings: Array<{ name: string; amount: number }>; deductions: Array<{ name: string; amount: number }>
    taxBreakup: Record<string, Record<string, unknown>>
    employee: { firstName: string; lastName: string; employeeCode: string; email: string | null; designation: { title: string } | null; department: { name: string } | null }
    payrollRun: { period: string; status: string; paidAt: string | null }
  }
  org: { name: string; slug: string }
}

function StatutoryBreakdown({ tb }: { tb: Record<string, Record<string, unknown>> }) {
  const num = (v: unknown) => (typeof v === "number" ? v : 0)
  const epf = tb.EPF as Record<string, unknown> | undefined
  const esi = tb.ESI as Record<string, unknown> | undefined
  const pt = tb.PT as Record<string, unknown> | undefined
  const lwf = tb.LWF as Record<string, unknown> | undefined
  const tds = tb.TDS as Record<string, unknown> | undefined
  const cost = tb.employerCost as Record<string, unknown> | undefined
  const rules = (tb.rules ?? {}) as Record<string, { version: number; effectiveFrom: string }>

  return (
    <div className="mt-5 space-y-4">
      {/* period + LOP */}
      <div className="grid gap-3 text-xs sm:grid-cols-3">
        <div className="rounded-lg bg-stone-50 px-3 py-2.5 ring-1 ring-inset ring-stone-100">
          <p className="text-stone-400">Payable days</p>
          <p className="mt-0.5 font-medium tabular-nums text-stone-700">{num(tb.payableDays) || "—"}{num(tb.daysInPeriod) ? ` / ${num(tb.daysInPeriod)}` : ""}{num(tb.lopDays) > 0 && <span className="ml-1 text-amber-700">({num(tb.lopDays)} LOP)</span>}</p>
        </div>
        <div className="rounded-lg bg-stone-50 px-3 py-2.5 ring-1 ring-inset ring-stone-100">
          <p className="text-stone-400">Gross (full month)</p>
          <p className="mt-0.5 font-medium tabular-nums text-stone-700">{money(num(tb.grossFull))}{num(tb.grossEarned) !== num(tb.grossFull) && <span className="ml-1 text-amber-700">→ {money(num(tb.grossEarned))}</span>}</p>
        </div>
        <div className="rounded-lg bg-stone-50 px-3 py-2.5 ring-1 ring-inset ring-stone-100">
          <p className="text-stone-400">Rule set applied</p>
          <p className="mt-0.5 font-medium text-stone-700">{Object.entries(rules).map(([k, s]) => `${k} v${s.version}`).join(" · ") || "—"}</p>
        </div>
      </div>

      {/* statutory detail grid */}
      <div className="grid gap-x-8 gap-y-5 text-xs sm:grid-cols-2">
        <div>
          <p className="mb-1.5 font-semibold text-stone-800">Provident Fund (EPF)</p>
          <ul className="space-y-1 text-stone-600">
            <li className="flex justify-between gap-4"><span>Statutory wage (capped)</span><span className="tabular-nums">{money(num(epf?.wage))}</span></li>
            <li className="flex justify-between gap-4"><span>Employee @ {num(epf?.employeeRate)}%</span><span className="tabular-nums font-medium text-rose-700">{money(num(epf?.amount))}</span></li>
            <li className="flex justify-between gap-4 text-stone-500"><span>Employer — EPS {num((epf?.employer as Record<string, unknown>)?.eps)} + EPF {num((epf?.employer as Record<string, unknown>)?.epf)} + EDLI {num((epf?.employer as Record<string, unknown>)?.edli)} + admin {num((epf?.employer as Record<string, unknown>)?.admin)}</span><span className="tabular-nums">{money(num((epf?.employer as Record<string, unknown>)?.total))}</span></li>
          </ul>
        </div>
        <div>
          <p className="mb-1.5 font-semibold text-stone-800">ESIC</p>
          {esi?.applicable ? (
            <ul className="space-y-1 text-stone-600">
              <li className="flex justify-between gap-4"><span>Employee @ {num(esi.rate)}%</span><span className="tabular-nums font-medium text-rose-700">{money(num(esi.amount))}</span></li>
              <li className="flex justify-between gap-4"><span>Employer @ {num(esi.employerRate)}%</span><span className="tabular-nums">{money(num(esi.employerAmount))}</span></li>
              <li className="text-stone-400">Wages within the ₹{num(esi.grossCeiling).toLocaleString("en-IN")} ceiling</li>
            </ul>
          ) : <p className="text-stone-400">Not applicable — monthly wages above the ₹{num(esi?.grossCeiling ?? 21000).toLocaleString("en-IN")} ceiling.</p>}
        </div>
        <div>
          <p className="mb-1.5 font-semibold text-stone-800">Professional tax{pt?.state ? ` (${pt.state})` : ""}</p>
          <ul className="space-y-1 text-stone-600">
            <li className="flex justify-between gap-4"><span>Monthly slab amount</span><span className="tabular-nums font-medium text-rose-700">{pt && num(pt.amount) > 0 ? money(num(pt.amount)) : "₹0"}</span></li>
            {pt?.februaryApplied ? <li className="text-stone-400">February override applied (state schedule)</li> : <li className="text-stone-400">Annual total within the ₹2,500 cap (Art. 276)</li>}
          </ul>
        </div>
        <div>
          <p className="mb-1.5 font-semibold text-stone-800">Income tax (TDS)</p>
          {num(tds?.monthly) > 0 ? (
            <ul className="space-y-1 text-stone-600">
              <li className="flex justify-between gap-4"><span>Annual projection</span><span className="tabular-nums">{money(num(tds?.annualGross))}</span></li>
              <li className="flex justify-between gap-4"><span>Taxable ({tds?.regime === "OLD" ? "old" : "new"} regime, − std {money(num(tds?.standardDeduction))})</span><span className="tabular-nums">{money(num(tds?.annualTaxable))}</span></li>
              <li className="flex justify-between gap-4"><span>Slab tax</span><span className="tabular-nums">{money(num(tds?.slabTax))}</span></li>
              {num(tds?.rebate87A) > 0 && <li className="flex justify-between gap-4 text-emerald-700"><span>§87A rebate</span><span className="tabular-nums">−{money(num(tds?.rebate87A))}</span></li>}
              {num(tds?.surcharge) > 0 && <li className="flex justify-between gap-4"><span>Surcharge @ {num(tds?.surchargeRate)}%{num(tds?.marginalRelief) > 0 ? " (marginal relief applied)" : ""}</span><span className="tabular-nums">{money(num(tds?.surcharge))}</span></li>}
              <li className="flex justify-between gap-4"><span>Health & education cess @ {num(tds?.cessRate)}%</span><span className="tabular-nums">{money(num(tds?.cess))}</span></li>
              <li className="flex justify-between gap-4 border-t border-stone-200 pt-1 font-medium"><span>Monthly TDS</span><span className="tabular-nums text-rose-700">{money(num(tds?.monthly))}</span></li>
            </ul>
          ) : <p className="text-stone-400">No tax deduction — annual taxable income {money(num(tds?.annualTaxable))} is within the §87A rebate limit.</p>}
        </div>
      </div>

      {/* employer contributions (CTC) */}
      <div className="rounded-lg border border-stone-200 px-4 py-3">
        <p className="text-xs font-semibold text-stone-800">Employer contributions (over gross — CTC)</p>
        <div className="mt-2 grid grid-cols-2 gap-x-6 gap-y-1.5 text-xs text-stone-600 sm:grid-cols-4">
          <span className="flex justify-between gap-3"><span>EPF</span><span className="tabular-nums">{money(num(cost?.epf))}</span></span>
          <span className="flex justify-between gap-3"><span>ESIC</span><span className="tabular-nums">{money(num(cost?.esi))}</span></span>
          <span className="flex justify-between gap-3"><span>Gratuity</span><span className="tabular-nums">{money(num(cost?.gratuity))}</span></span>
          <span className="flex justify-between gap-3"><span>LWF</span><span className="tabular-nums">{money(num(cost?.lwf))}</span></span>
        </div>
        <p className="mt-2 border-t border-stone-100 pt-2 text-xs font-medium text-stone-700">Total employer cost <span className="float-right tabular-nums">{money(num(cost?.total))} /mo</span></p>
      </div>
    </div>
  )
}

export function PayslipViewPage({ runId, payslipId, onBack, role }: { runId: string; payslipId: string; onBack: () => void; role: string }) {
  const { data, loading, error } = useApi<PayslipData>(`/api/v1/tenant/payroll/runs/${runId}/payslips/${payslipId}`)
  const isEmployee = role === "EMPLOYEE"

  if (loading) return <LoadingRows rows={6} />
  if (error || !data) return <div className="p-6"><EmptyState title={error || "Payslip unavailable"} description={isEmployee ? "You can only view your own payslips." : undefined} /></div>

  const p = data.payslip
  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <div className="flex items-center justify-between print:hidden">
        <button onClick={onBack} className="inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900"><ArrowLeft className="h-4 w-4" />Back</button>
        <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.print()}><Printer className="mr-1.5 h-4 w-4" />Print / PDF</Button>
      </div>

      <div className="rounded-xl border border-stone-200 bg-white p-6 sm:p-8">
        <div className="flex items-start justify-between border-b border-stone-100 pb-5">
          <div>
            <p className="text-lg font-semibold text-stone-900">{data.org.name}</p>
            <p className="text-xs text-stone-400">{data.org.slug}.workzenhr.in, payslip for {periodLabel(p.payrollRun.period)}</p>
          </div>
          <div className="text-right">
            <StatusPill status={p.payrollRun.status} />
            {p.payrollRun.paidAt && <p className="mt-1 text-[11px] text-stone-400">paid {fmtDate(p.payrollRun.paidAt)}</p>}
          </div>
        </div>

        <div className="grid grid-cols-2 gap-4 border-b border-stone-100 py-4 text-sm sm:grid-cols-4">
          <div><p className="text-xs text-stone-400">Employee</p><p className="mt-0.5 font-medium">{p.employee.firstName} {p.employee.lastName}</p></div>
          <div><p className="text-xs text-stone-400">Employee ID</p><p className="mt-0.5">{p.employee.employeeCode}</p></div>
          <div><p className="text-xs text-stone-400">Designation</p><p className="mt-0.5">{p.employee.designation?.title || "—"}</p></div>
          <div><p className="text-xs text-stone-400">Department</p><p className="mt-0.5">{p.employee.department?.name || "—"}</p></div>
        </div>

        <div className="grid gap-6 py-4 sm:grid-cols-2">
          <div>
            <p className="mb-2 text-sm font-semibold text-stone-900">Earnings</p>
            <ul className="divide-y divide-stone-100 text-sm">
              {p.earnings.map((l) => <li key={l.name} className="flex justify-between py-1.5"><span className="text-stone-600">{l.name}</span><span className="tabular-nums">{money(l.amount)}</span></li>)}
              <li className="flex justify-between pt-1.5 font-medium"><span>Total earnings</span><span className="tabular-nums">{money(p.totalEarnings)}</span></li>
            </ul>
          </div>
          <div>
            <p className="mb-2 text-sm font-semibold text-stone-900">Deductions</p>
            <ul className="divide-y divide-stone-100 text-sm">
              {p.deductions.map((l) => <li key={l.name} className="flex justify-between py-1.5"><span className="text-stone-600">{l.name}</span><span className="tabular-nums">{money(l.amount)}</span></li>)}
              {p.deductions.length === 0 && <li className="py-1.5 text-sm text-stone-400">No deductions this period</li>}
              <li className="flex justify-between pt-1.5 font-medium"><span>Total deductions</span><span className="tabular-nums text-rose-700">{money(p.totalDeductions)}</span></li>
            </ul>
          </div>
        </div>

        <div className="flex items-center justify-between rounded-lg bg-stone-900 px-5 py-4 text-white">
          <div>
            <p className="text-xs text-stone-300">Net pay</p>
            <p className="text-xs text-stone-400">Gross {money(p.gross)} − deductions {money(p.totalDeductions)}</p>
          </div>
          <p className="text-2xl font-semibold tabular-nums">{money(p.netPay)}</p>
        </div>

        {/* statutory computation detail (designed) */}
        <details className="mt-4 rounded-lg border border-stone-100 bg-stone-50/60 p-3" open>
          <summary className="cursor-pointer text-xs font-medium text-stone-700">Statutory computation detail</summary>
          <div className="px-1 pt-1 text-xs">
            <StatutoryBreakdown tb={p.taxBreakup} />
          </div>
        </details>

        <p className="mt-4 flex items-center gap-1.5 text-[11px] text-stone-400"><FileText className="h-3 w-3" />System-generated payslip, computed from versioned statutory rules in force for this period. © {new Date().getFullYear()} WorkZenHR</p>
      </div>
    </div>
  )
}
