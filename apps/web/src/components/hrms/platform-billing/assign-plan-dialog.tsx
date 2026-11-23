"use client"
// Assign plan dialog — moved from platform-billing.tsx.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Switch } from "@/components/ui/switch"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

export function AssignPlanDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data } = useApi<{ tenants: Array<{ id: string; name: string; slug: string; status: string }> }>("/api/v1/platform/tenants?pageSize=100", [open])
  const { data: plans } = useApi<{ plans: Array<{ id: string; code: string; name: string; isActive: boolean; trialDays: number }> }>(open ? "/api/v1/platform/plans" : null, [open])
  const [form, setForm] = useState({ tenantId: "", planId: "", billingCycle: "MONTHLY", trial: false })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/platform/subscriptions", "POST", form)
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to assign plan")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Assign plan to organization</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label htmlFor="assign-tenant">Organization</Label>
            <Select value={form.tenantId} onValueChange={(v) => setForm((f) => ({ ...f, tenantId: v }))}>
              <SelectTrigger id="assign-tenant" className="border-stone-200"><SelectValue placeholder="Select organization" /></SelectTrigger>
              <SelectContent className="max-h-60">
                {(data?.tenants || []).filter((t) => t.status !== "DELETED").map((t) => <SelectItem key={t.id} value={t.id}>{t.name} ({t.slug})</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="assign-plan">Plan</Label>
            <Select value={form.planId} onValueChange={(v) => setForm((f) => ({ ...f, planId: v }))}>
              <SelectTrigger id="assign-plan" className="border-stone-200"><SelectValue placeholder="Select plan" /></SelectTrigger>
              <SelectContent>{(plans?.plans || []).filter((p) => p.isActive).map((p) => <SelectItem key={p.id} value={p.id}>{p.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="assign-cycle">Billing cycle</Label>
            <Select value={form.billingCycle} onValueChange={(v) => setForm((f) => ({ ...f, billingCycle: v }))}>
              <SelectTrigger id="assign-cycle" className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent><SelectItem value="MONTHLY">Monthly</SelectItem><SelectItem value="ANNUAL">Annual</SelectItem></SelectContent>
            </Select>
          </div>
          <label className="flex items-center justify-between rounded-md border border-stone-200 px-3 py-2 text-sm">
            <span>Start as trial <span className="text-xs text-stone-400">(if plan supports)</span></span>
            <Switch checked={form.trial} onCheckedChange={(v) => setForm((f) => ({ ...f, trial: v }))} />
          </label>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.tenantId || !form.planId} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Assign</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
