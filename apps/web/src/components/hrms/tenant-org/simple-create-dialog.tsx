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

export function SimpleCreateDialog({ dialog, onOpenChange, employees, onDone }: {
  dialog: { kind: "dept" | "desig" | "shift" | "holiday" } | null; onOpenChange: (v: boolean) => void
  employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string }>; onDone: () => void
}) {
  const [form, setForm] = useState<Record<string, string>>({})
  const [working, setWorking] = useState(false)
  if (!dialog) return null

  const set = (k: string, v: string) => setForm((f) => ({ ...f, [k]: v }))

  const submit = async () => {
    setWorking(true)
    try {
      if (dialog.kind === "dept") {
        await mutate("/api/v1/tenant/departments", "POST", { name: form.name, description: form.description || undefined })
        toast.success("Department created")
      } else if (dialog.kind === "desig") {
        await mutate("/api/v1/tenant/designations", "POST", { title: form.title, level: parseInt(form.level || "4"), departmentId: form.departmentId || null })
        toast.success("Designation created")
      } else if (dialog.kind === "shift") {
        await mutate("/api/v1/tenant/shifts", "POST", { name: form.name, startTime: form.startTime || "09:00", endTime: form.endTime || "18:00", breakMinutes: parseInt(form.breakMinutes || "45"), graceMinutes: parseInt(form.graceMinutes || "15") })
        toast.success("Shift created")
      } else if (dialog.kind === "holiday") {
        await mutate("/api/v1/tenant/holidays", "POST", { name: form.name, date: form.date, type: form.type || "PUBLIC" })
        toast.success("Holiday added")
      }
      onOpenChange(false)
      setForm({})
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{dialog.kind === "dept" ? "New department" : dialog.kind === "desig" ? "New designation" : dialog.kind === "shift" ? "New shift" : "New holiday"}</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          {dialog.kind === "dept" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="Engineering" /></div>
            <div className="space-y-1"><Label>Description</Label><Input value={form.description || ""} onChange={(e) => set("description", e.target.value)} className="border-stone-200" /></div>
          </>)}
          {dialog.kind === "desig" && (<>
            <div className="space-y-1"><Label>Title *</Label><Input value={form.title || ""} onChange={(e) => set("title", e.target.value)} className="border-stone-200" placeholder="Senior Software Engineer" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Level</Label><Input type="number" value={form.level || "4"} onChange={(e) => set("level", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>Department</Label><Input value={form.departmentId || ""} disabled placeholder="optional" className="border-stone-200" /></div>
            </div>
          </>)}
          {dialog.kind === "shift" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="General (9–6)" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Start</Label><Input type="time" value={form.startTime || "09:00"} onChange={(e) => set("startTime", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>End</Label><Input type="time" value={form.endTime || "18:00"} onChange={(e) => set("endTime", e.target.value)} className="border-stone-200" /></div>
            </div>
          </>)}
          {dialog.kind === "holiday" && (<>
            <div className="space-y-1"><Label>Name *</Label><Input value={form.name || ""} onChange={(e) => set("name", e.target.value)} className="border-stone-200" placeholder="Diwali" /></div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Date *</Label><Input type="date" value={form.date || ""} onChange={(e) => set("date", e.target.value)} className="border-stone-200" /></div>
              <div className="space-y-1">
                <Label>Type</Label>
                <Select value={form.type || "PUBLIC"} onValueChange={(v) => set("type", v)}>
                  <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                  <SelectContent><SelectItem value="PUBLIC">Public</SelectItem><SelectItem value="OPTIONAL">Optional</SelectItem><SelectItem value="COMPANY">Company</SelectItem></SelectContent>
                </Select>
              </div>
            </div>
          </>)}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
