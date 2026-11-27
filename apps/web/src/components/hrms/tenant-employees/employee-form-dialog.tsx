"use client"
import { useEffect, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { mutate, ApiClientError, useApi } from "@/lib/client/api"
import { Loader2 } from "lucide-react"
import { EmployeePicker } from "@/components/hrms/employee-picker"
import { STATUSES, TYPES, emptyForm, type EmpFormData } from "./types"

type FormErrors = Partial<Record<keyof EmpFormData, string>>

const FIELD_TAB: Partial<Record<keyof EmpFormData, "basics" | "job" | "statutory">> = {
  firstName: "basics", lastName: "basics", email: "basics", phone: "basics", dob: "basics", gender: "basics",
  departmentId: "job", designationId: "job", managerId: "job", shiftId: "job", workLocation: "job", joiningDate: "job", employmentType: "job", employmentStatus: "job", exitDate: "job",
  pan: "statutory", uan: "statutory", esiNumber: "statutory", bankName: "statutory", bankAccountNumber: "statutory", bankIfsc: "statutory", taxRegime: "statutory", ptState: "statutory",
}

function validateEmployeeForm(form: EmpFormData): FormErrors {
  const errs: FormErrors = {}
  if (!form.firstName.trim()) errs.firstName = "First name is required"
  if (!form.lastName.trim()) errs.lastName = "Last name is required"
  if (!form.email.trim()) errs.email = "Work email is required"
  else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim())) errs.email = "Enter a valid email address"
  if (!form.joiningDate) errs.joiningDate = "Joining date is required"
  if (form.pan && !/^[A-Z]{5}[0-9]{4}[A-Z]$/.test(form.pan)) errs.pan = "Format: AAAAA9999A"
  if (form.uan && !/^\d{12}$/.test(form.uan)) errs.uan = "UAN must be 12 digits"
  if (form.bankIfsc && !/^[A-Z]{4}0[A-Z0-9]{6}$/.test(form.bankIfsc)) errs.bankIfsc = "Format: HDFC0001234"
  if (form.ptState && !/^[A-Z]{2}$/.test(form.ptState)) errs.ptState = "Use 2-letter state code"
  return errs
}

// ---------------- create / edit dialog ----------------
export function EmployeeFormDialog({ open, onOpenChange, mode, initial, departments, designations, onDone }: {
  open: boolean; onOpenChange: (v: boolean) => void; mode: "create" | "edit"
  initial?: Partial<EmpFormData> & { id?: string }
  departments: Array<{ id: string; name: string }>; designations: Array<{ id: string; title: string }>
  onDone: () => void
}) {
  const [form, setForm] = useState<EmpFormData>({ ...emptyForm, ...initial })
  const [errors, setErrors] = useState<FormErrors>({})
  const [tab, setTab] = useState<"basics" | "job" | "statutory">("basics")
  const [saving, setSaving] = useState(false)
  const { data: shiftData } = useApi<{ shifts: Array<{ id: string; name: string; startTime: string; endTime: string }> }>(open ? "/api/v1/tenant/shifts" : null)

  // Reset on the closed → open transition (not during render).
  useEffect(() => {
    if (!open) return
    void Promise.resolve().then(() => {
      setForm({ ...emptyForm, ...initial } as EmpFormData)
      setErrors({})
      setTab("basics")
    })
  }, [open, initial?.id])

  const set = (k: keyof EmpFormData, v: string) => {
    setForm((f) => ({ ...f, [k]: v }))
    if (errors[k]) setErrors((e) => ({ ...e, [k]: undefined }))
  }

  const submit = async () => {
    const nextErrors = validateEmployeeForm(form)
    if (Object.keys(nextErrors).length > 0) {
      setErrors(nextErrors)
      const firstKey = Object.keys(nextErrors)[0] as keyof EmpFormData
      setTab(FIELD_TAB[firstKey] || "basics")
      return
    }
    setSaving(true)
    try {
      const payload = {
        ...form,
        email: form.email,
        phone: form.phone || null, dob: form.dob || null, gender: form.gender || null,
        departmentId: form.departmentId || null, designationId: form.designationId || null, managerId: form.managerId || null,
        workLocation: form.workLocation || null,
        shiftId: form.shiftId || null,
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
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{mode === "create" ? "Add employee" : `Edit — ${initial?.firstName} ${initial?.lastName}`}</DialogTitle>
          <DialogDescription>{mode === "create" ? "Add a person to your organization's directory." : "Update this employee's profile details."}</DialogDescription>
        </DialogHeader>
        <DialogBody className="py-1">
          <Tabs value={tab} onValueChange={(v) => setTab(v as "basics" | "job" | "statutory")}>
            <TabsList className="mb-4 grid w-full grid-cols-3">
              <TabsTrigger value="basics">Basics</TabsTrigger>
              <TabsTrigger value="job">Job &amp; Shift</TabsTrigger>
              <TabsTrigger value="statutory">Statutory &amp; Bank</TabsTrigger>
            </TabsList>

            <TabsContent value="basics" className="grid gap-3.5 sm:grid-cols-2">
              <div className="space-y-1">
                <Label htmlFor="emp-first-name">First name *</Label>
                <Input id="emp-first-name" value={form.firstName} onChange={(e) => set("firstName", e.target.value)} aria-invalid={!!errors.firstName} />
                {errors.firstName && <p className="text-xs text-rose-600">{errors.firstName}</p>}
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-last-name">Last name *</Label>
                <Input id="emp-last-name" value={form.lastName} onChange={(e) => set("lastName", e.target.value)} aria-invalid={!!errors.lastName} />
                {errors.lastName && <p className="text-xs text-rose-600">{errors.lastName}</p>}
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-email">Work email *</Label>
                <Input id="emp-email" type="email" value={form.email} onChange={(e) => set("email", e.target.value)} disabled={mode === "edit"} aria-invalid={!!errors.email} />
                {errors.email && <p className="text-xs text-rose-600">{errors.email}</p>}
              </div>
              <div className="space-y-1"><Label htmlFor="emp-phone">Phone</Label><Input id="emp-phone" value={form.phone} onChange={(e) => set("phone", e.target.value)} /></div>
              <div className="space-y-1"><Label htmlFor="emp-dob">Date of birth</Label><Input id="emp-dob" type="date" value={form.dob} onChange={(e) => set("dob", e.target.value)} /></div>
              <div className="space-y-1">
                <Label htmlFor="emp-gender">Gender</Label>
                <Select value={form.gender || undefined} onValueChange={(v) => set("gender", v)}>
                  <SelectTrigger id="emp-gender"><SelectValue placeholder="Select" /></SelectTrigger>
                  <SelectContent><SelectItem value="MALE">Male</SelectItem><SelectItem value="FEMALE">Female</SelectItem><SelectItem value="OTHER">Other</SelectItem></SelectContent>
                </Select>
              </div>
            </TabsContent>

            <TabsContent value="job" className="grid gap-3.5 sm:grid-cols-2">
              <div className="space-y-1">
                <Label htmlFor="emp-department">Department</Label>
                <Select value={form.departmentId || undefined} onValueChange={(v) => set("departmentId", v)}>
                  <SelectTrigger id="emp-department"><SelectValue placeholder="Select" /></SelectTrigger>
                  <SelectContent>{departments.map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}</SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-designation">Designation</Label>
                <Select value={form.designationId || undefined} onValueChange={(v) => set("designationId", v)}>
                  <SelectTrigger id="emp-designation"><SelectValue placeholder="Select" /></SelectTrigger>
                  <SelectContent>{designations.map((d) => <SelectItem key={d.id} value={d.id}>{d.title}</SelectItem>)}</SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-manager">Reporting manager</Label>
                <EmployeePicker id="emp-manager" value={form.managerId} onChange={(id) => set("managerId", id)} placeholder="Search manager…" excludeId={initial?.id} />
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-shift">Work shift</Label>
                <Select value={form.shiftId || undefined} onValueChange={(v) => set("shiftId", v)}>
                  <SelectTrigger id="emp-shift"><SelectValue placeholder="Default (first shift)" /></SelectTrigger>
                  <SelectContent>
                    {(shiftData?.shifts || []).map((s) => <SelectItem key={s.id} value={s.id}>{s.name} ({s.startTime}–{s.endTime})</SelectItem>)}
                  </SelectContent>
                </Select>
                <p className="text-[11px] text-muted-foreground">Drives grace, late and overtime calculation on punch.</p>
              </div>
              <div className="space-y-1"><Label htmlFor="emp-location">Work location</Label><Input id="emp-location" value={form.workLocation} onChange={(e) => set("workLocation", e.target.value)} placeholder="Bengaluru / Remote" /></div>
              <div className="space-y-1">
                <Label htmlFor="emp-joining">Joining date *</Label>
                <Input id="emp-joining" type="date" value={form.joiningDate} onChange={(e) => set("joiningDate", e.target.value)} aria-invalid={!!errors.joiningDate} />
                {errors.joiningDate && <p className="text-xs text-rose-600">{errors.joiningDate}</p>}
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-type">Employment type</Label>
                <Select value={form.employmentType} onValueChange={(v) => set("employmentType", v)}>
                  <SelectTrigger id="emp-type"><SelectValue /></SelectTrigger>
                  <SelectContent>{TYPES.map((t) => <SelectItem key={t} value={t}>{t.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-status">Employment status</Label>
                <Select value={form.employmentStatus} onValueChange={(v) => set("employmentStatus", v)}>
                  <SelectTrigger id="emp-status"><SelectValue /></SelectTrigger>
                  <SelectContent>{STATUSES.map((s) => <SelectItem key={s} value={s}>{s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}</SelectItem>)}</SelectContent>
                </Select>
              </div>
              <div className="space-y-1"><Label htmlFor="emp-exit">Last working day</Label><Input id="emp-exit" type="date" value={form.exitDate} onChange={(e) => set("exitDate", e.target.value)} /></div>
            </TabsContent>

            <TabsContent value="statutory" className="grid gap-3.5 sm:grid-cols-2">
              <div className="space-y-1">
                <Label htmlFor="emp-pan">PAN</Label>
                <Input id="emp-pan" value={form.pan} onChange={(e) => set("pan", e.target.value.toUpperCase())} placeholder="AAAAA9999A" maxLength={10} aria-invalid={!!errors.pan} />
                {errors.pan && <p className="text-xs text-rose-600">{errors.pan}</p>}
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-uan">UAN (EPFO)</Label>
                <Input id="emp-uan" value={form.uan} onChange={(e) => set("uan", e.target.value.replace(/\D/g, ""))} placeholder="12 digits" maxLength={12} aria-invalid={!!errors.uan} />
                {errors.uan && <p className="text-xs text-rose-600">{errors.uan}</p>}
              </div>
              <div className="space-y-1"><Label htmlFor="emp-esi">ESIC IP number</Label><Input id="emp-esi" value={form.esiNumber} onChange={(e) => set("esiNumber", e.target.value)} placeholder="Optional" /></div>
              <div className="space-y-1"><Label htmlFor="emp-bank">Bank name</Label><Input id="emp-bank" value={form.bankName} onChange={(e) => set("bankName", e.target.value)} placeholder="HDFC Bank" /></div>
              <div className="space-y-1"><Label htmlFor="emp-account">Account number</Label><Input id="emp-account" value={form.bankAccountNumber} onChange={(e) => set("bankAccountNumber", e.target.value.replace(/\D/g, ""))} inputMode="numeric" /></div>
              <div className="space-y-1">
                <Label htmlFor="emp-ifsc">IFSC</Label>
                <Input id="emp-ifsc" value={form.bankIfsc} onChange={(e) => set("bankIfsc", e.target.value.toUpperCase())} placeholder="HDFC0001234" maxLength={11} aria-invalid={!!errors.bankIfsc} />
                {errors.bankIfsc && <p className="text-xs text-rose-600">{errors.bankIfsc}</p>}
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-regime">Income-tax regime</Label>
                <Select value={form.taxRegime} onValueChange={(v) => set("taxRegime", v)}>
                  <SelectTrigger id="emp-regime"><SelectValue /></SelectTrigger>
                  <SelectContent><SelectItem value="NEW">New regime</SelectItem><SelectItem value="OLD">Old regime</SelectItem></SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="emp-pt">PT state code</Label>
                <Input id="emp-pt" value={form.ptState} onChange={(e) => set("ptState", e.target.value.toUpperCase())} placeholder="KA / MH / WB" maxLength={2} aria-invalid={!!errors.ptState} />
                {errors.ptState && <p className="text-xs text-rose-600">{errors.ptState}</p>}
              </div>
            </TabsContent>
          </Tabs>
        </DialogBody>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={saving}>Cancel</Button>
          <Button onClick={submit} disabled={saving}>
            {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}{mode === "create" ? "Add employee" : "Save changes"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
