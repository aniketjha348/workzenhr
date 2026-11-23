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
import type { GoalRow } from "./types"

export function NewGoalDialog({ open, onOpenChange, employees, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; employees: Array<{ id: string; firstName: string; lastName: string }>; onDone: () => void }) {
  const [form, setForm] = useState({ employeeId: "", title: "", description: "", target: "", dueDate: "" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/performance/goals", "POST", { employeeId: form.employeeId, title: form.title, description: form.description || null, target: form.target || null, dueDate: form.dueDate || null })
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
        <DialogHeader><DialogTitle>Assign goal</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Employee</Label>
            <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent className="max-h-56">{employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1"><Label>Title *</Label><Input value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" placeholder="Ship design-system v2" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Target</Label><Input value={form.target} onChange={(e) => setForm((f) => ({ ...f, target: e.target.value }))} className="border-stone-200" placeholder="100%" /></div>
            <div className="space-y-1"><Label>Due date</Label><Input type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Description</Label><Textarea rows={2} value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.employeeId || !form.title} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Assign</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

export function GoalProgressDialog({ goal, onOpenChange, onDone }: { goal: GoalRow | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [progress, setProgress] = useState(0)
  const [working, setWorking] = useState(false)
  if (!goal) return null
  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-sm">
        <DialogHeader><DialogTitle>Update goal progress</DialogTitle></DialogHeader>
        <p className="text-sm text-stone-600">{goal.title}</p>
        <div className="py-1">
          <input type="range" min={0} max={100} value={progress || goal.progress} onChange={(e) => setProgress(+e.target.value)} className="w-full accent-emerald-700" aria-label="Progress percent" />
          <p className="mt-1 text-center text-sm font-medium tabular-nums">{progress || goal.progress}%</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={async () => {
            setWorking(true)
            try {
              await mutate(`/api/v1/tenant/performance/goals/${goal.id}`, "PATCH", { progress: progress || goal.progress })
              toast.success("Progress updated")
              onOpenChange(false)
              onDone()
            } catch (e) {
              toast.error(e instanceof Error ? e.message : "Failed")
            } finally {
              setWorking(false)
            }
          }} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
