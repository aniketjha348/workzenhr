"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Textarea } from "@/components/ui/textarea"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

export function JobDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ title: "", location: "", employmentType: "FULL_TIME", openings: "1", minSalary: "", maxSalary: "", description: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/tenant/recruitment/jobs", "POST", {
        title: form.title, location: form.location || null, employmentType: form.employmentType,
        openings: parseInt(form.openings) || 1,
        minSalary: form.minSalary ? parseInt(form.minSalary) : null, maxSalary: form.maxSalary ? parseInt(form.maxSalary) : null,
        description: form.description || null,
      })
      toast.success("Job opening created")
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
        <DialogHeader><DialogTitle>New job opening</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="job-title">Title *</Label><Input id="job-title" value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" placeholder="Senior Frontend Engineer" /></div>
            <div className="space-y-1"><Label htmlFor="job-location">Location</Label><Input id="job-location" value={form.location} onChange={(e) => setForm((f) => ({ ...f, location: e.target.value }))} className="border-stone-200" placeholder="Bengaluru / Remote" /></div>
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <Label htmlFor="job-type">Type</Label>
              <Select value={form.employmentType} onValueChange={(v) => setForm((f) => ({ ...f, employmentType: v }))}>
                <SelectTrigger id="job-type" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="FULL_TIME">Full-time</SelectItem><SelectItem value="PART_TIME">Part-time</SelectItem><SelectItem value="CONTRACT">Contract</SelectItem><SelectItem value="INTERN">Intern</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1"><Label htmlFor="job-openings">Openings</Label><Input id="job-openings" type="number" value={form.openings} onChange={(e) => setForm((f) => ({ ...f, openings: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="job-min-salary">Min ₹</Label><Input id="job-min-salary" type="number" value={form.minSalary} onChange={(e) => setForm((f) => ({ ...f, minSalary: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="job-max-salary">Max ₹</Label><Input id="job-max-salary" type="number" value={form.maxSalary} onChange={(e) => setForm((f) => ({ ...f, maxSalary: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label htmlFor="job-description">Description</Label><Textarea id="job-description" rows={3} value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.title} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
