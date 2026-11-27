"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Textarea } from "@/components/ui/textarea"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, LoadingRows, EmptyState, ErrorState, ConfirmDialog } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Megaphone, Plus, Trash2, Loader2 } from "lucide-react"

interface AnnRow { id: string; title: string; body: string; audience: string; priority: string; publishedAt: string | null; createdAt: string; department: { name: string } | null; createdBy: string | null }

export function AnnouncementsPage({ role }: { role: string }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER"].includes(role)
  const { data, loading, error, refresh } = useApi<{ total: number; announcements: AnnRow[] }>("/api/v1/tenant/announcements?pageSize=50")
  const [createOpen, setCreateOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<AnnRow | null>(null)

  return (
    <div className="space-y-5">
      <PageHeader title="Announcements" description="Company-wide and department communications." breadcrumbs={["Communicate", "Announcements"]}
        actions={canManage && <Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New announcement</Button>} />

      {loading ? <LoadingRows rows={5} /> : error ? <ErrorState message={error} onRetry={refresh} /> : (
        <div className="grid gap-4 lg:grid-cols-2">
          {data?.announcements.map((a) => (
            <div key={a.id} className="group rounded-xl border border-stone-200 bg-white p-5">
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700"><Megaphone className="h-4 w-4" /></span>
                  <div>
                    <p className="font-medium">{a.title}</p>
                    <p className="text-xs text-stone-400">{a.audience === "ALL" ? "Everyone" : a.department?.name || "Department"} · {fmtDate(a.publishedAt || a.createdAt)}</p>
                  </div>
                </div>
                <div className="flex items-center gap-1.5">
                  <StatusPill status={a.priority} />
                  {canManage && (
                    <Button variant="ghost" size="icon" className="h-8 w-8 text-stone-400 group-hover:text-rose-600" onClick={() => setDeleteTarget(a)} aria-label={`Delete ${a.title}`}><Trash2 className="h-3.5 w-3.5" /></Button>
                  )}
                </div>
              </div>
              <p className="mt-3 text-sm leading-relaxed text-stone-600">{a.body}</p>
            </div>
          ))}
          {data?.announcements.length === 0 && <div className="lg:col-span-2"><EmptyState title="No announcements" description="Published announcements appear here for everyone in the workspace." icon={<Megaphone className="h-5 w-5" />} /></div>}
        </div>
      )}

      <AnnouncementDialog open={createOpen} onOpenChange={setCreateOpen} onDone={refresh} />
      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Delete "${deleteTarget?.title}"?`} description="The announcement is removed for everyone." confirmLabel="Delete" destructive
        onConfirm={async () => { if (deleteTarget) { try { await mutate(`/api/v1/tenant/announcements/${deleteTarget.id}`, "DELETE"); toast.success("Deleted"); setDeleteTarget(null); refresh() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") } } }} />
    </div>
  )
}

export function AnnouncementDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data: deptData } = useApi<{ departments: Array<{ id: string; name: string }> }>("/api/v1/tenant/departments")
  const [form, setForm] = useState({ title: "", body: "", audience: "ALL", departmentId: "", priority: "NORMAL" })
  const [working, setWorking] = useState(false)
  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/tenant/announcements", "POST", { ...form, departmentId: form.departmentId || null, publish: true })
      toast.success("Announcement published")
      onOpenChange(false)
      setForm({ title: "", body: "", audience: "ALL", departmentId: "", priority: "NORMAL" })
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
        <DialogHeader><DialogTitle>Publish announcement</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label htmlFor="ann-title">Title *</Label><Input id="ann-title" value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="ann-body">Body *</Label><Textarea id="ann-body" rows={4} value={form.body} onChange={(e) => setForm((f) => ({ ...f, body: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Audience</Label>
              <Select value={form.audience} onValueChange={(v) => setForm((f) => ({ ...f, audience: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="ALL">Everyone</SelectItem><SelectItem value="DEPARTMENT">Department</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Priority</Label>
              <Select value={form.priority} onValueChange={(v) => setForm((f) => ({ ...f, priority: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="NORMAL">Normal</SelectItem><SelectItem value="HIGH">High</SelectItem><SelectItem value="URGENT">Urgent</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          {form.audience === "DEPARTMENT" && (
            <div className="space-y-1">
              <Label htmlFor="ann-department">Department</Label>
              <Select value={form.departmentId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v }))}>
                <SelectTrigger id="ann-department" className="border-stone-200" aria-invalid={form.audience === "DEPARTMENT" && !form.departmentId}><SelectValue placeholder="Select" /></SelectTrigger>
                <SelectContent>{deptData?.departments.map((d) => <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          )}
          {form.audience === "DEPARTMENT" && !form.departmentId && <p role="alert" className="text-xs font-medium text-rose-600">Select a department before publishing.</p>}
          {(!form.title || !form.body) && <p className="text-xs text-muted-foreground">Title and body are required to publish.</p>}
          <p className="text-xs text-stone-400">In-app notifications are sent to the audience immediately.</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.title || !form.body || (form.audience === "DEPARTMENT" && !form.departmentId)}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Publish</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
