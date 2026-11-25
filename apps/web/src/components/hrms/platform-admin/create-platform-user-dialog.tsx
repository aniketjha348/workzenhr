"use client"
// Add platform user dialog — moved from platform-admin.tsx.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

export function CreatePlatformUserDialog({ open, onOpenChange, onCreated }: { open: boolean; onOpenChange: (v: boolean) => void; onCreated: () => void }) {
  const [form, setForm] = useState({ email: "", name: "", role: "SUPPORT", password: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/platform/users", "POST", form)
      toast.success("Platform user created")
      onOpenChange(false)
      setForm({ email: "", name: "", role: "SUPPORT", password: "" })
      onCreated()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Add platform user</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="platform-user-name">Name</Label><Input id="platform-user-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="platform-user-email">Email</Label><Input id="platform-user-email" type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="platform-user-role">Role</Label>
              <Select value={form.role} onValueChange={(v) => setForm((f) => ({ ...f, role: v }))}>
                <SelectTrigger id="platform-user-role" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="SUPER_ADMIN">Super Admin</SelectItem><SelectItem value="SUPPORT">Support Agent</SelectItem><SelectItem value="FINANCE">Finance</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1"><Label htmlFor="platform-user-password">Password</Label><Input id="platform-user-password" type="password" value={form.password} onChange={(e) => setForm((f) => ({ ...f, password: e.target.value }))} className="border-stone-200" placeholder="min 8 chars" autoComplete="new-password" /></div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.email || !form.name || form.password.length < 8} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
