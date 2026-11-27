"use client"
// Upgrade notice shown when a tenant opens a module their plan does not include.
import { ArrowUpRight, Lock } from "lucide-react"
import { Button } from "@/components/ui/button"
import { MODULES, cheapestPlanWithModule } from "@/lib/plans"

export function PlanUpgradeNotice({ moduleKey, canUpgrade, onUpgrade }: { moduleKey: string; canUpgrade: boolean; onUpgrade: () => void }) {
  const mod = MODULES.find((m) => m.key === moduleKey)
  const plan = cheapestPlanWithModule(moduleKey)
  return (
    <div className="mx-auto mt-10 max-w-lg rounded-xl border border-stone-200 bg-white p-8 text-center shadow-sm">
      <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-emerald-50 ring-8 ring-emerald-50/50">
        <Lock className="h-5 w-5 text-emerald-700" aria-hidden />
      </div>
      <h1 className="mt-4 text-lg font-semibold text-stone-900">{mod?.name ?? "This module"} is not in your plan</h1>
      <p className="mt-2 text-sm leading-relaxed text-stone-500">{mod?.tagline}</p>
      {plan && (
        <p className="mt-3 text-sm text-stone-700">
          Included from <strong>{plan.name}</strong> — ₹{plan.priceMonthly}/employee/month.
        </p>
      )}
      {canUpgrade ? (
        <>
          <Button onClick={onUpgrade} className="mt-5 bg-emerald-700 text-white hover:bg-emerald-800">
            View plans & upgrade <ArrowUpRight className="ml-1.5 h-4 w-4" aria-hidden />
          </Button>
          <p className="mt-3 text-xs text-stone-500">Billing → Change plan. Upgrades apply immediately after payment.</p>
        </>
      ) : (
        <p className="mt-5 text-sm text-stone-500">Ask an organization administrator to upgrade this workspace in Billing.</p>
      )}
    </div>
  )
}
