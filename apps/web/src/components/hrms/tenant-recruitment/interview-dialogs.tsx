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
import type { AppRow, InterviewRow } from "./types"

export function ScheduleInterviewDialog({ interview, onOpenChange, employees, onDone }: { interview: { app: AppRow } | null; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ round: "1", scheduledFor: "", mode: "VIDEO", interviewerId: "" })
  const [working, setWorking] = useState(false)
  if (!interview) return null
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/recruitment/interviews", "POST", {
        applicationId: interview.app.id, round: parseInt(form.round) || 1,
        scheduledFor: new Date(form.scheduledFor).toISOString(), mode: form.mode, interviewerId: form.interviewerId || null,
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
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Schedule interview — {interview.app.candidate.firstName} {interview.app.candidate.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Round</Label><Input type="number" value={form.round} onChange={(e) => setForm((f) => ({ ...f, round: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label>Mode</Label>
              <Select value={form.mode} onValueChange={(v) => setForm((f) => ({ ...f, mode: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="VIDEO">Video</SelectItem><SelectItem value="PHONE">Phone</SelectItem><SelectItem value="ONSITE">Onsite</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1"><Label>Date & time *</Label><Input type="datetime-local" value={form.scheduledFor} onChange={(e) => setForm((f) => ({ ...f, scheduledFor: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1">
            <Label>Interviewer</Label>
            <Select value={form.interviewerId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, interviewerId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select interviewer" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.scheduledFor} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Schedule</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

export function FeedbackDialog({ interview, onOpenChange, onDone }: { interview: InterviewRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [feedback, setFeedback] = useState("")
  const [rating, setRating] = useState("4")
  const [working, setWorking] = useState(false)
  if (!interview) return null
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/tenant/recruitment/interviews/${interview.id}`, "PATCH", { status: "COMPLETED", feedback: feedback || null, rating: parseInt(rating) })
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
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Interview feedback — {interview.application.candidate.firstName} {interview.application.candidate.lastName}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Rating</Label>
            <Select value={rating} onValueChange={setRating}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent>{[1, 2, 3, 4, 5].map((n) => <SelectItem key={n} value={String(n)}>{"★".repeat(n)} ({n})</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Feedback</Label><Textarea rows={4} value={feedback} onChange={(e) => setFeedback(e.target.value)} className="border-stone-200" placeholder="Strengths, concerns, recommendation…" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Submit feedback</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
