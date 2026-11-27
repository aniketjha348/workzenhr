"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { EmployeePicker } from "@/components/hrms/employee-picker"
import { Loader2 } from "lucide-react"

export function StructureDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", grossMonthly: "", basicPercent: "50", hraPercent: "20", effectiveFrom: new Date().toISOString().slice(0, 10), note: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/structures", "POST", {
        employeeId: form.employeeId, grossMonthly: Number(form.grossMonthly),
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
            <EmployeePicker id="structure-employee" value={form.employeeId} onChange={(id) => setForm((f) => ({ ...f, employeeId: id }))} placeholder="Search employee…" />
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1"><Label>Gross INR/mo</Label><Input type="number" value={form.grossMonthly} onChange={(e) => setForm((f) => ({ ...f, grossMonthly: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Basic %</Label><Input type="number" value={form.basicPercent} onChange={(e) => setForm((f) => ({ ...f, basicPercent: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>HRA %</Label><Input type="number" value={form.hraPercent} onChange={(e) => setForm((f) => ({ ...f, hraPercent: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Effective from</Label><Input type="date" value={form.effectiveFrom} onChange={(e) => setForm((f) => ({ ...f, effectiveFrom: e.target.value }))} className="border-stone-200" /></div>
          <p className="text-xs text-stone-500">Conveyance (INR 1,600) and medical (INR 1,250) allowances are added automatically; the remainder becomes Special Allowance. Creating a new structure deactivates the previous one.</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId || !(Number(form.grossMonthly) > 0)} className="bg-primary hover:bg-primary/90">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save structure</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
