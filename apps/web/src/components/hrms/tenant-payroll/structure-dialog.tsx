"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

export function StructureDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }>; onDone: () => void }) {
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
