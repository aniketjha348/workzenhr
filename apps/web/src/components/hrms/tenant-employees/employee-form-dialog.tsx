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
import { STATUSES, TYPES, emptyForm, type EmpFormData } from "./types"

// ---------------- create / edit dialog ----------------
export function EmployeeFormDialog({ open, onOpenChange, mode, initial, departments, designations, employees, onDone }: {
  open: boolean; onOpenChange: (v: boolean) => void; mode: "create" | "edit"
  initial?: Partial<EmpFormData> & { id?: string }
  departments: Array<{ id: string; name: string }>; designations: Array<{ id: string; title: string }>
  employees: Array<{ id: string; firstName: string; lastName: string }>
  onDone: () => void
}) {
  const [form, setForm] = useState<EmpFormData>({ ...emptyForm, ...initial })
  const [saving, setSaving] = useState(false)
  const [lastId, setLastId] = useState<string | undefined>(undefined)
  if (open && initial?.id !== lastId) {
    setLastId(initial?.id)
    setForm({ ...emptyForm, ...initial } as EmpFormData)
  }

  const set = (k: keyof EmpFormData, v: string) => setForm((f) => ({ ...f, [k]: v }))

  const submit = async () => {
    setSaving(true)
    try {
      const payload = {
        ...form,
        email: form.email,
        phone: form.phone || null, dob: form.dob || null, gender: form.gender || null,
        departmentId: form.departmentId || null, designationId: form.designationId || null, managerId: form.managerId || null,
        workLocation: form.workLocation || null,
        exitDate: form.exitDate || null,
        pan: form.pan || null, uan: form.uan || null, esiNumber: form.esiNumber || null,
        bankName: form.bankName || null, bankAccountNumber: form.bankAccountNumber || null, bankIfsc: form.bankIfsc || null,
        taxRegime: form.taxRegime || "NEW", ptState: form.ptState || null,
      }
      if (mode === "create") {
        await mutate("/api/v1/tenant/employees", "POST", payload)
        toast.success(`${form.firstName} ${form.lastName} added to your organization`)
      } else {
        await mutate(`/api/v1/tenant/employees/${initial?.id}`, "PATCH", payload)
        toast.success("Employee updated")
      }
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader><DialogTitle>{mode === "create" ? "Add employee" : `Edit — ${initial?.firstName} ${initial?.lastName}`}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1 sm:grid-cols-2">
          <p className="col-span-full text-xs font-semibold uppercase tracking-wider text-stone-500">Personal details</p>
          <div className="space-y-1"><Label htmlFor="emp-first-name">First name *</Label><Input id="emp-first-name" value={form.firstName} onChange={(e) => set("firstName", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="emp-last-name">Last name *</Label><Input id="emp-last-name" value={form.lastName} onChange={(e) => set("lastName", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="emp-email">Work email *</Label><Input id="emp-email" type="email" value={form.email} onChange={(e) => set("email", e.target.value)} className="border-stone-200" disabled={mode === "edit"} /></div>
          <div className="space-y-1"><Label htmlFor="emp-phone">Phone</Label><Input id="emp-phone" value={form.phone} onChange={(e) => set("phone", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="emp-dob">Date of birth</Label><Input id="emp-dob" type="date" value={form.dob} onChange={(e) => set("dob", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label htmlFor="emp-gender">Gender</Label>
            <Select value={form.gender || undefined} onValueChange={(v) => set("gender", v)}>
              <SelectTrigger id="emp-gender" className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent><SelectItem value="MALE">Male</SelectItem><SelectItem value="FEMALE">Female</SelectItem><SelectItem value="OTHER">Other</SelectItem></SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="emp-department">Department</Label>
            <Select value={form.departmentId || undefined} onValueChange={(v) => set("departmentId", v)}>
              <SelectTrigger id="emp-department" className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent>{departments.map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="emp-designation">Designation</Label>
            <Select value={form.designationId || undefined} onValueChange={(v) => set("designationId", v)}>
              <SelectTrigger id="emp-designation" className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent>{designations.map((d) => <SelectItem key={d.id} value={d.id}>{d.title}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="emp-manager">Reporting manager</Label>
            <Select value={form.managerId || undefined} onValueChange={(v) => set("managerId", v)}>
              <SelectTrigger id="emp-manager" className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">
                {employees.filter((e) => e.id !== initial?.id).map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <p className="col-span-full mt-1 border-t border-stone-100 pt-4 text-xs font-semibold uppercase tracking-wider text-stone-500">Employment</p>
          <div className="space-y-1"><Label htmlFor="emp-location">Work location</Label><Input id="emp-location" value={form.workLocation} onChange={(e) => set("workLocation", e.target.value)} className="border-stone-200" placeholder="Bengaluru / Remote" /></div>
          <div className="space-y-1"><Label htmlFor="emp-joining">Joining date *</Label><Input id="emp-joining" type="date" value={form.joiningDate} onChange={(e) => set("joiningDate", e.target.value)} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label htmlFor="emp-type">Employment type</Label>
            <Select value={form.employmentType} onValueChange={(v) => set("employmentType", v)}>
              <SelectTrigger id="emp-type" className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{TYPES.map((t) => <SelectItem key={t} value={t}>{t.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label htmlFor="emp-status">Employment status</Label>
            <Select value={form.employmentStatus} onValueChange={(v) => set("employmentStatus", v)}>
              <SelectTrigger id="emp-status" className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{STATUSES.map((s) => <SelectItem key={s} value={s}>{s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label htmlFor="emp-exit">Last working day</Label><Input id="emp-exit" type="date" value={form.exitDate} onChange={(e) => set("exitDate", e.target.value)} className="border-stone-200" /></div>
          <p className="col-span-full mt-1 border-t border-stone-100 pt-4 text-xs font-semibold uppercase tracking-wider text-stone-500">Statutory &amp; payment details</p>
          <div className="space-y-1"><Label htmlFor="emp-pan">PAN</Label><Input id="emp-pan" value={form.pan} onChange={(e) => set("pan", e.target.value.toUpperCase())} className="border-stone-200" placeholder="AAAAA9999A" maxLength={10} /></div>
          <div className="space-y-1"><Label htmlFor="emp-uan">UAN (EPFO)</Label><Input id="emp-uan" value={form.uan} onChange={(e) => set("uan", e.target.value.replace(/\D/g, ""))} className="border-stone-200" placeholder="12 digits" maxLength={12} /></div>
          <div className="space-y-1"><Label htmlFor="emp-esi">ESIC IP number</Label><Input id="emp-esi" value={form.esiNumber} onChange={(e) => set("esiNumber", e.target.value)} className="border-stone-200" placeholder="Optional" /></div>
          <div className="space-y-1"><Label htmlFor="emp-bank">Bank name</Label><Input id="emp-bank" value={form.bankName} onChange={(e) => set("bankName", e.target.value)} className="border-stone-200" placeholder="HDFC Bank" /></div>
          <div className="space-y-1"><Label htmlFor="emp-account">Account number</Label><Input id="emp-account" value={form.bankAccountNumber} onChange={(e) => set("bankAccountNumber", e.target.value.replace(/\D/g, ""))} className="border-stone-200" inputMode="numeric" /></div>
          <div className="space-y-1"><Label htmlFor="emp-ifsc">IFSC</Label><Input id="emp-ifsc" value={form.bankIfsc} onChange={(e) => set("bankIfsc", e.target.value.toUpperCase())} className="border-stone-200" placeholder="HDFC0001234" maxLength={11} /></div>
          <div className="space-y-1">
            <Label htmlFor="emp-regime">Income-tax regime</Label>
            <Select value={form.taxRegime} onValueChange={(v) => set("taxRegime", v)}>
              <SelectTrigger id="emp-regime" className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent><SelectItem value="NEW">New regime</SelectItem><SelectItem value="OLD">Old regime</SelectItem></SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label htmlFor="emp-pt">PT state code</Label><Input id="emp-pt" value={form.ptState} onChange={(e) => set("ptState", e.target.value.toUpperCase())} className="border-stone-200" placeholder="KA / MH / WB" maxLength={2} /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={saving}>Cancel</Button>
          <Button onClick={submit} disabled={saving || !form.firstName || !form.lastName || !form.email || !form.joiningDate} className="bg-emerald-700 hover:bg-emerald-800">
            {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}{mode === "create" ? "Add employee" : "Save changes"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
