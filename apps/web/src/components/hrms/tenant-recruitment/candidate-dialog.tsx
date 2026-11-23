"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { UserSearch, Loader2 } from "lucide-react"
import type { JobRow } from "./types"

export function CandidateDialog({ open, onOpenChange, jobs, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; jobs: JobRow[]; onDone: () => void }) {
  const [form, setForm] = useState({ firstName: "", lastName: "", email: "", phone: "", source: "CAREER_PAGE", jobOpeningId: "", resumeName: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message?: string }>("/api/v1/tenant/recruitment/candidates", "POST", {
        ...form, phone: form.phone || null, resumeName: form.resumeName || null, jobOpeningId: form.jobOpeningId || undefined,
      })
      toast.success(res.message || "Candidate added")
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
        <DialogHeader><DialogTitle>Add candidate</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>First name *</Label><Input value={form.firstName} onChange={(e) => setForm((f) => ({ ...f, firstName: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Last name *</Label><Input value={form.lastName} onChange={(e) => setForm((f) => ({ ...f, lastName: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Email *</Label><Input type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Phone</Label><Input value={form.phone} onChange={(e) => setForm((f) => ({ ...f, phone: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Source</Label>
              <Select value={form.source} onValueChange={(v) => setForm((f) => ({ ...f, source: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="CAREER_PAGE">Career page</SelectItem><SelectItem value="REFERRAL">Referral</SelectItem><SelectItem value="LINKEDIN">LinkedIn</SelectItem><SelectItem value="AGENCY">Agency</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Add to job <span className="text-stone-400">(optional)</span></Label>
              <Select value={form.jobOpeningId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, jobOpeningId: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue placeholder="None" /></SelectTrigger>
                <SelectContent>{jobs.filter((j) => j.status === "OPEN").map((j) => <SelectItem key={j.id} value={j.id}>{j.title}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.firstName || !form.lastName || !form.email} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}<UserSearch className="mr-2 h-4 w-4" />Add candidate</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
