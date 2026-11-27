"use client"
import { Landmark, History } from "lucide-react"
import { localDateInput } from "@/lib/client/format"
import type { RuleRow } from "./types"
import { Panel } from "@/components/hrms/primitives"

function ruleSummaryLines(key: string, config: Record<string, unknown>): string[] {
  const num = (v: unknown, fallback = 0) => (typeof v === "number" ? v : fallback)
  const rs: string[] = []
  switch (key) {
    case "EPF":
      rs.push(`Employee ${num(config.employeeRate)}% of basic (wage ceiling ₹${num(config.wageCeiling).toLocaleString("en-IN")}/mo)`)
      rs.push(`Employer ${num(config.employerRate)}% - EPS ${num(config.epsRate)}% + EPF ${num(config.employerRate) - num(config.epsRate)}% + EDLI ${num(config.edliRate)}% + admin ${num(config.adminRate)}%`)
      break
    case "ESI":
      rs.push(`Employee ${num(config.employeeRate)}% - Employer ${num(config.employerRate)}% of wages`)
      rs.push(`Applies while monthly wages â‰¤ ₹${num(config.grossCeiling).toLocaleString("en-IN")}`)
      break
    case "PT":
      rs.push(`State: ${config.state ?? "-"} - slabs on monthly earned gross`)
      rs.push(`Annual cap Rs ${num(config.annualCap).toLocaleString("en-IN")} (Art. 276)${config.februaryAmount ? ` - February Rs ${num(config.februaryAmount)}` : ""}`)
      break
    case "TDS":
      rs.push(`${config.regime === "OLD" ? "Old" : "New"} regime - standard deduction Rs ${num(config.standardDeduction).toLocaleString("en-IN")}`)
      rs.push(`87A rebate up to Rs ${num((config.rebate87A as Record<string, unknown>)?.maxIncome, 1200000).toLocaleString("en-IN")} taxable - cess ${num(config.cessRate)}%`)
      break
    case "GRATUITY":
      rs.push(`Provision ${num(config.rate)}% of basic (15/26 ÷ 12)`)
      rs.push("Employer cost line - not a deduction")
      break
    case "LWF":
      rs.push(config.enabled ? `Employee Rs ${num(config.employeeAmount)} - Employer Rs ${num(config.employerAmount)} (${String(config.frequency ?? "").toLowerCase().replace("_", "-")})` : "Not enabled - configure your state's schedule")
      rs.push("Labour Welfare Fund, state-specific")
      break
    default:
      rs.push("Custom rule")
  }
  return rs
}

export function fmtEffective(iso: string): string {
  const [y, m, d] = iso.split("-")
  const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
  return `${d} ${months[Number(m) - 1]} ${y}`
}

export function StatutoryRulesPanel({ rules, loading, canManage, onEdit }: { rules: RuleRow[]; loading: boolean; canManage: boolean; onEdit: (key: string, name: string, config: Record<string, unknown>) => void }) {
  const byKey = new Map<string, RuleRow[]>()
  for (const r of rules) {
    const list = byKey.get(r.key) || []
    list.push(r)
    byKey.set(r.key, list)
  }
  // latest version per key = max effectiveFrom, then max numeric version
  const latest = (list: RuleRow[]) =>
    list.slice().sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom) || (b.version - a.version))[0]
  const todayLocal = localDateInput()

  if (loading) return <div className="h-24 animate-pulse rounded-lg bg-stone-100" />

  return (
    <section aria-labelledby="statutory-rules-title" className="space-y-3">
      <div className="flex items-end justify-between gap-3">
        <div>
          <h2 id="statutory-rules-title" className="text-base font-semibold">Statutory rules</h2>
          <p className="mt-0.5 text-sm text-stone-500">Every payroll run resolves the rule versions <span className="text-stone-700">in force for that month</span> - compliance changes are new versions, never code changes.</p>
        </div>
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {Array.from(byKey.entries()).map(([key, list]) => {
          const cur = latest(list)
          const history = list.filter((r) => r !== cur)
          const inForce = cur.effectiveFrom <= todayLocal
          return (
            <Panel key={key} className="flex flex-col p-5">
              <div className="mb-2 flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Landmark className="h-4 w-4 text-stone-400" />
                  <h3 className="text-sm font-semibold">{cur.name}</h3>
                </div>
                <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${inForce ? "bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20" : "bg-amber-50 text-amber-800 ring-1 ring-inset ring-amber-600/25"}`}>
                  v{cur.version}{inForce ? " - in force" : " - future"}
                </span>
              </div>
              <ul className="mb-3 space-y-1 text-xs leading-relaxed text-stone-600">
                {ruleSummaryLines(key, cur.config).map((l) => <li key={l} className="flex gap-1.5"><span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-stone-300" />{l}</li>)}
              </ul>
              <div className="mt-auto space-y-2.5">
                <p className="text-[11px] text-stone-400">Effective {fmtEffective(cur.effectiveFrom)}</p>
                {history.length > 0 && (
                  <p className="flex items-center gap-1.5 text-[11px] text-stone-400"><History className="h-3 w-3" />{history.map((h) => `v${h.version} effective ${fmtEffective(h.effectiveFrom)}`).join(" - ")}</p>
                )}
                {canManage && (
                  <button onClick={() => onEdit(cur.key, cur.name, cur.config)} className="text-xs font-medium text-emerald-700 underline-offset-2 hover:underline">
                    Edit configuration â†’
                  </button>
                )}
              </div>
            </Panel>
          )
        })}
      </div>
    </section>
  )
}
