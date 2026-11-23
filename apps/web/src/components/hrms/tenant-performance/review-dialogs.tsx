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
import { Star, Loader2 } from "lucide-react"
import type { ReviewRow } from "./types"

export function NewReviewDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", cycle: `FY${new Date().getFullYear()}-H2`, dueDate: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/performance/reviews", "POST", { employeeId: form.employeeId, cycle: form.cycle, dueDate: form.dueDate || null })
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
        <DialogHeader><DialogTitle>Start performance review</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Employee</Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Cycle</Label><Input value={form.cycle} onChange={(e) => setForm((f) => ({ ...f, cycle: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Due date</Label><Input type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} className="border-stone-200" /></div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Start</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

export function ReviewFeedbackDialog({ review, onOpenChange, onDone }: { review: ReviewRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ managerRating: "4", strengths: "", improvements: "" })
  const [working, setWorking] = useState(false)
  if (!review) return null
  const submit = async () => {
    setWorking(true)
    try {
      await mutate(`/api/v1/tenant/performance/reviews/${review.id}`, "PATCH", {
        managerRating: parseInt(form.managerRating), strengths: form.strengths || null, improvements: form.improvements || null,
      })
      toast.success("Manager feedback saved")
      onOpenChange(false)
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
        <DialogHeader><DialogTitle>Manager review — {review.employee.firstName} {review.employee.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Rating</Label>
            <Select value={form.managerRating} onValueChange={(v) => setForm((f) => ({ ...f, managerRating: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{[1, 2, 3, 4, 5].map((n) => <SelectItem key={n} value={String(n)}><Star className="inline h-3 w-3 text-amber-500" /> {n} / 5</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Strengths</Label><Textarea rows={2} value={form.strengths} onChange={(e) => setForm((f) => ({ ...f, strengths: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Areas to improve</Label><Textarea rows={2} value={form.improvements} onChange={(e) => setForm((f) => ({ ...f, improvements: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
