"use client"
// Plan create/edit dialog — moved from platform-billing.tsx.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Textarea } from "@/components/ui/textarea"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Switch } from "@/components/ui/switch"
import { MODULES } from "@/lib/plans"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

interface PlanRow {
  id: string; code: string; name: string; description: string; priceMonthly: number; priceAnnual: number
  maxEmployees: number; trialDays: number; features: string[]; modules?: string[]; isActive: boolean; subscribers: number
  /** True for built-in plan codes whose module bundle is defined in lib/plans.ts. */
  catalogManaged?: boolean
}

export function PlanDialog({ plan, open, onOpenChange, onDone }: { plan: PlanRow | null; open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState(() => ({
    code: plan?.code || "", name: plan?.name || "", description: plan?.description || "",
    priceMonthly: plan?.priceMonthly ?? 0, priceAnnual: plan?.priceAnnual ?? 0,
    maxEmployees: plan?.maxEmployees ?? 0, trialDays: plan?.trialDays ?? 0,
    features: (plan?.features || []).join("\n"),
    modules: plan?.modules || ["core"],
  }))
  const [working, setWorking] = useState(false)
  // reinit when opening for a different plan
  const [lastPlanId, setLastPlanId] = useState<string | null>(null)
  if (open && plan && plan.id !== lastPlanId) {
    setLastPlanId(plan.id)
    setForm({ code: plan.code, name: plan.name, description: plan.description, priceMonthly: plan.priceMonthly, priceAnnual: plan.priceAnnual, maxEmployees: plan.maxEmployees, trialDays: plan.trialDays, features: plan.features.join("\n"), modules: plan.modules || ["core"] })
  }

  const submit = async () => {
    setWorking(true)
    try {
      const payload = { ...form, features: form.features.split("\n").map((s) => s.trim()).filter(Boolean), maxEmployees: Number(form.maxEmployees), trialDays: Number(form.trialDays), priceMonthly: Number(form.priceMonthly), priceAnnual: Number(form.priceAnnual) }
      if (plan) {
        await mutate(`/api/v1/platform/plans/${plan.id}`, "PATCH", payload)
        toast.success("Plan updated")
      } else {
        await mutate("/api/v1/platform/plans", "POST", payload)
        toast.success("Plan created")
      }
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
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>{plan ? `Edit plan — ${plan.name}` : "Create plan"}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="plan-code">Code</Label><Input id="plan-code" value={form.code} disabled={!!plan} onChange={(e) => setForm((f) => ({ ...f, code: e.target.value.toUpperCase() }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="plan-name">Name</Label><Input id="plan-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label htmlFor="plan-description">Description</Label><Input id="plan-description" value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="plan-price-monthly">₹ / employee / month</Label><Input id="plan-price-monthly" type="number" value={form.priceMonthly} onChange={(e) => setForm((f) => ({ ...f, priceMonthly: +e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="plan-price-annual">₹ / employee / year</Label><Input id="plan-price-annual" type="number" value={form.priceAnnual} onChange={(e) => setForm((f) => ({ ...f, priceAnnual: +e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="plan-max-employees">Max employees (0 = unlimited)</Label><Input id="plan-max-employees" type="number" value={form.maxEmployees} onChange={(e) => setForm((f) => ({ ...f, maxEmployees: +e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="plan-trial-days">Trial days</Label><Input id="plan-trial-days" type="number" value={form.trialDays} onChange={(e) => setForm((f) => ({ ...f, trialDays: +e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label htmlFor="plan-features">Features (one per line)</Label><Textarea id="plan-features" rows={5} value={form.features} onChange={(e) => setForm((f) => ({ ...f, features: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1.5">
            <Label>Modules included</Label>
            <p className="text-xs text-stone-500">Core is always included. Untick everything else to make a core-only plan.</p>
            {plan?.catalogManaged ? (
              // Explicit, because saving module changes for a built-in plan silently does nothing.
              <p className="rounded-md bg-amber-50 px-2 py-1.5 text-xs text-amber-800">
                This plan code is catalog-managed: its modules are defined in the application code
                (lib/plans.ts) and edits here do not change entitlements. Create a custom plan code
                to manage modules from this screen.
              </p>
            ) : null}
            <div className="grid grid-cols-2 gap-1.5 rounded-lg border border-stone-200 p-2.5">
              {MODULES.map((m) => (
                <label key={m.key} className="flex items-center justify-between gap-2 text-sm text-stone-700">
                  {m.name}
                  <Switch
                    checked={m.key === "core" || form.modules.includes(m.key)}
                    disabled={m.key === "core"}
                    onCheckedChange={(v) =>
                      setForm((f) => ({ ...f, modules: v ? [...f.modules, m.key] : f.modules.filter((k) => k !== m.key) }))
                    }
                  />
                </label>
              ))}
            </div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.code || !form.name} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
