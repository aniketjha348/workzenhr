"use client"
import { useApi, mutate, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { fmtDate, money, periodLabel } from "@/lib/client/format"
import { Button } from "@/components/ui/button"
import { LoadingRows, ErrorState } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Printer, ArrowLeft, FileText, Download, Mail } from "lucide-react"
import { toast } from "sonner"
import { useState } from "react"
import type { PayslipData } from "./types"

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
  const { data, loading, error, refresh } = useApi<PayslipData>(`/api/v1/tenant/payroll/runs/${runId}/payslips/${payslipId}`)
  const isEmployee = role === "EMPLOYEE"
  const [pdfBusy, setPdfBusy] = useState(false)
  const [emailBusy, setEmailBusy] = useState(false)
  const emailPdf = async () => {
    setEmailBusy(true)
    try {
      const res = await mutate<{ message?: string }>(`/api/v1/tenant/payroll/payslips/${payslipId}/email`, "POST", {})
      toast.success(res?.message || "Payslip emailed")
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Email failed")
    } finally {
      setEmailBusy(false)
    }
  }
  const downloadPdf = async () => {
    setPdfBusy(true)
    try {
      const code = data?.payslip?.employee?.employeeCode || "payslip"
      const period = data?.payslip?.payrollRun?.period || ""
      await downloadViaApi(`/api/v1/tenant/payroll/payslips/${payslipId}/pdf`, `payslip-${code}-${period}.pdf`)
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "PDF download failed")
    } finally {
      setPdfBusy(false)
    }
  }

  if (loading) return <LoadingRows rows={6} />
  if (error) return <div className="p-6"><ErrorState message={error} onRetry={refresh} /></div>
  if (!data) return <div className="p-6"><ErrorState message={isEmployee ? "You can only view your own payslips." : "Payslip unavailable"} /></div>

  const p = data.payslip
  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <div className="flex items-center justify-between print:hidden">
        <button onClick={onBack} className="inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900"><ArrowLeft className="h-4 w-4" />Back</button>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" className="border-stone-200" onClick={downloadPdf} disabled={pdfBusy} aria-label="Download payslip PDF"><Download className="mr-1.5 h-4 w-4" />{pdfBusy ? "Preparing…" : "Download PDF"}</Button>
          <Button variant="outline" size="sm" className="border-stone-200" onClick={emailPdf} disabled={emailBusy} aria-label="Email payslip to employee"><Mail className="mr-1.5 h-4 w-4" />{emailBusy ? "Sending…" : "Email"}</Button>
          <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.print()}><Printer className="mr-1.5 h-4 w-4" />Print / PDF</Button>
        </div>
      </div>

      <div className="payslip-print rounded-xl border border-stone-200 bg-white p-6 sm:p-8">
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
