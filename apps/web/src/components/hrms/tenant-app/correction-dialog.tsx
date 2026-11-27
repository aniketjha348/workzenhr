"use client"
// Employee-filed attendance correction request (ESS). Approval lives in the
// attendance page inbox for managers/HR.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Textarea } from "@/components/ui/textarea"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { localDateInput } from "@/lib/client/format"
import { Loader2 } from "lucide-react"

const STATUSES = ["PRESENT", "HALF_DAY", "LATE", "ABSENT"] as const

export function CorrectionDialog({ open, onOpenChange, onDone }: {
  open: boolean
  onOpenChange: (v: boolean) => void
  onDone: () => void
}) {
  const today = localDateInput()
  const [form, setForm] = useState({ date: today, requestedStatus: "PRESENT", requestedCheckIn: "", requestedCheckOut: "", reason: "" })
  const [working, setWorking] = useState(false)
  const timeError = Boolean(form.requestedCheckIn && form.requestedCheckOut && form.requestedCheckIn > form.requestedCheckOut)
  const statusError = form.requestedStatus === "ABSENT" && Boolean(form.requestedCheckIn || form.requestedCheckOut)

  const submit = async () => {
    if (timeError || statusError) return
    setWorking(true)
    try {
      const res = await mutate<{ message?: string }>("/api/v1/tenant/attendance/corrections", "POST", {
        date: form.date,
        requestedStatus: form.requestedStatus,
        requestedCheckIn: form.requestedCheckIn || undefined,
        requestedCheckOut: form.requestedCheckOut || undefined,
        reason: form.reason.trim(),
      })
      toast.success(res?.message || "Correction request submitted")
      onOpenChange(false)
      onDone()
      setForm({ date: localDateInput(), requestedStatus: "PRESENT", requestedCheckIn: "", requestedCheckOut: "", reason: "" })
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to submit correction")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Request attendance correction</DialogTitle></DialogHeader>
        <div className="space-y-3 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="corr-date">Date *</Label>
              <Input id="corr-date" type="date" max={today} value={form.date} onChange={(e) => setForm((f) => ({ ...f, date: e.target.value }))} className="border-stone-200" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="corr-status">Correct status *</Label>
              <Select value={form.requestedStatus} onValueChange={(v) => setForm((f) => ({ ...f, requestedStatus: v }))}>
                <SelectTrigger id="corr-status" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {STATUSES.map((s) => <SelectItem key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase().replace("_", " ")}</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
          </div>
          {(timeError || statusError) && (
            <p role="alert" className="rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
              {timeError ? "Check-out must be after check-in." : "An ABSENT request should not include check-in or check-out times."}
            </p>
          )}
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="corr-in">Check-in (HH:MM)</Label>
              <Input id="corr-in" type="time" value={form.requestedCheckIn} onChange={(e) => setForm((f) => ({ ...f, requestedCheckIn: e.target.value }))} className="border-stone-200" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="corr-out">Check-out (HH:MM)</Label>
              <Input id="corr-out" type="time" value={form.requestedCheckOut} onChange={(e) => setForm((f) => ({ ...f, requestedCheckOut: e.target.value }))} className="border-stone-200" />
            </div>
          </div>
          <div className="space-y-1">
            <Label htmlFor="corr-reason">Reason *</Label>
            <Textarea id="corr-reason" rows={2} value={form.reason} onChange={(e) => setForm((f) => ({ ...f, reason: e.target.value }))} className="border-stone-200" placeholder="e.g. forgot to punch check-out, was in client meeting" />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.date || form.reason.trim().length < 5 || timeError || statusError}>
            {working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Submit request
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
