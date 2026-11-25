"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDateTime } from "@/lib/client/format"
import { PageHeader, DataTable, StatusBadge, ConfirmDialog, EmployeeAvatar, type Column } from "@/components/hrms/primitives"
import { Plus, KeyRound, Mail, Loader2 } from "lucide-react"
import { ROLE_LABELS } from "@/lib/rbac"
import type { TeamUserRow } from "./types"

export function TeamPage({ currentUserId }: { currentUserId: string }) {
  const { data, loading, error, refresh } = useApi<{ users: TeamUserRow[] }>("/api/v1/tenant/team")
  const { data: empList } = useApi<{ employees: Array<{ id: string; firstName: string; lastName: string; employeeCode: string; email: string | null }> }>("/api/v1/tenant/employees?pageSize=200")
  const [inviteOpen, setInviteOpen] = useState(false)
  const [form, setForm] = useState({ email: "", name: "", role: "EMPLOYEE", employeeId: "" })
  const [working, setWorking] = useState(false)
  const [confirm, setConfirm] = useState<{ title: string; desc: string; run: () => Promise<void> } | null>(null)

  const invite = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string; inviteToken: string; emailSent?: boolean }>("/api/v1/tenant/team", "POST", { ...form, employeeId: form.employeeId || null })
      if (res.emailSent) {
        toast.success("Invitation emailed", { description: res.message })
      } else {
        // Email is not configured/degraded: surface the single-use link so the
        // admin can share it instead of silently losing the invitation.
        const link = `${window.location.origin}/invite/accept?token=${res.inviteToken}`
        toast.info("Share this invite link", { description: link, duration: 30000 })
      }
      setInviteOpen(false)
      setForm({ email: "", name: "", role: "EMPLOYEE", employeeId: "" })
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const updateUser = async (userId: string, payload: Record<string, unknown>, successMsg: string) => {
    try {
      const res = await mutate<{ message?: string; resetToken?: string }>("/api/v1/tenant/team", "PATCH", { userId, ...payload })
      if (res.resetToken) toast.info("Password reset", { description: `${res.message} Token: ${res.resetToken}`, duration: 15000 })
      else toast.success(successMsg)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    }
  }

  const columns: Column<TeamUserRow>[] = [
    { key: "name", header: "User", sortValue: (r) => r.name, render: (r) => (
      <div className="flex items-center gap-2.5">
        <EmployeeAvatar name={r.name} id={r.id} size="sm" />
        <div><p className="font-medium">{r.name}{r.id === currentUserId && <span className="ml-1.5 text-[10px] font-normal text-stone-400">(you)</span>}</p><p className="text-xs text-stone-400">{r.email}</p></div>
      </div>
    ) },
    {
      key: "role", header: "Role", render: (r) => (
        <Select value={r.role} onValueChange={(v) => updateUser(r.id, { role: v }, "Role updated")} disabled={r.role === "OWNER"}>
          <SelectTrigger className="h-8 w-[170px] border-stone-200 text-sm"><SelectValue /></SelectTrigger>
          <SelectContent>
            {(["HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"] as const).map((role) => (
              <SelectItem key={role} value={role}>{ROLE_LABELS[role]}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      ),
    },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "employee", header: "Linked employee", hideOnMobile: true, render: (r) => r.employee ? `${r.employee.firstName} ${r.employee.lastName}` : <span className="text-stone-300">—</span> },
    { key: "lastLogin", header: "Last login", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.lastLoginAt ? fmtDateTime(r.lastLoginAt) : "never"}</span> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ title: `Reset password for ${r.email}?`, desc: "Sessions are terminated and a single-use password reset link is generated.", run: async () => { await updateUser(r.id, { resetPassword: true }, "Password reset") } })}><KeyRound className="mr-1 h-3.5 w-3.5" />Reset</Button>
        {r.role !== "OWNER" && (
          <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ title: `${r.status === "ACTIVE" ? "Suspend" : "Reactivate"} ${r.name}?`, desc: r.status === "ACTIVE" ? "Their access is revoked immediately." : "They regain access.", run: async () => { await updateUser(r.id, { status: r.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" }, "Status updated") } })}>
            {r.status === "ACTIVE" ? "Suspend" : "Activate"}
          </Button>
        )}
      </div>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader title="Workspace users" description="Accounts that can sign in to this organization's HRMS, with their roles." breadcrumbs={["Admin", "Workspace users"]}
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setInviteOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Invite user</Button>} />
      <DataTable columns={columns} rows={data?.users || []} loading={loading} error={error} onRetry={refresh} searchKeys={(r) => `${r.name} ${r.email} ${r.role}`} pageSize={10} emptyTitle="No users" />

      <Dialog open={inviteOpen} onOpenChange={setInviteOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader><DialogTitle>Invite workspace user</DialogTitle></DialogHeader>
          <div className="grid gap-3.5 py-1">
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Name *</Label><Input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>Email *</Label><Input type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
            </div>
            <div className="space-y-1">
              <Label>Role</Label>
              <Select value={form.role} onValueChange={(v) => setForm((f) => ({ ...f, role: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {(["HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"] as const).map((role) => (
                    <SelectItem key={role} value={role}>{ROLE_LABELS[role]}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label>Link to employee record <span className="text-stone-400">(optional — required for ESS)</span></Label>
              <Select value={form.employeeId || undefined} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v, email: empList?.employees.find((x) => x.id === v)?.email || f.email }))}>
                <SelectTrigger className="border-stone-200"><SelectValue placeholder="None" /></SelectTrigger>
                <SelectContent className="max-h-56">
                  {empList?.employees.map((e) => <SelectItem key={e.id} value={e.id}>{e.firstName} {e.lastName} ({e.employeeCode})</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
            <p className="text-xs text-stone-400">A single-use invitation token is generated. Share it securely; it expires in 24 hours.</p>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setInviteOpen(false)} disabled={working}>Cancel</Button>
            <Button onClick={invite} disabled={working || !form.email || !form.name} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}<Mail className="mr-2 h-4 w-4" />Invite</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} confirmLabel="Confirm" loading={working}
        onConfirm={async () => { if (confirm) { setWorking(true); await confirm.run(); setWorking(false); setConfirm(null) } }} />
    </div>
  )
}
