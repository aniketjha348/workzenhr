"use client"
// Record payment dialog — moved from platform-billing.tsx.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { Loader2 } from "lucide-react"

export function RecordPaymentDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data } = useApi<{ tenants: Array<{ id: string; name: string; slug: string; status: string }> }>("/api/v1/platform/tenants?pageSize=100", [open])
  const [form, setForm] = useState({ tenantId: "", amount: "", status: "PAID", provider: "MANUAL", reference: "", description: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/platform/payments", "POST", { ...form, amount: parseInt(form.amount) || 0, reference: form.reference || undefined, description: form.description || undefined })
      toast.success("Payment recorded")
      onOpenChange(false)
      setForm({ tenantId: "", amount: "", status: "PAID", provider: "MANUAL", reference: "", description: "" })
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to record")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Record a payment</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label htmlFor="record-tenant">Organization</Label>
            <Select value={form.tenantId} onValueChange={(v) => setForm((f) => ({ ...f, tenantId: v }))}>
              <SelectTrigger id="record-tenant" className="border-stone-200"><SelectValue placeholder="Select organization" /></SelectTrigger>
              <SelectContent className="max-h-60">{(data?.tenants || []).filter((t) => t.status !== "DELETED").map((t) => <SelectItem key={t.id} value={t.id}>{t.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="record-amount">Amount (₹)</Label><Input id="record-amount" type="number" value={form.amount} onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label htmlFor="record-status">Status</Label>
              <Select value={form.status} onValueChange={(v) => setForm((f) => ({ ...f, status: v }))}>
                <SelectTrigger id="record-status" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="PAID">Paid</SelectItem><SelectItem value="FAILED">Failed</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="record-provider">Provider</Label>
              <Select value={form.provider} onValueChange={(v) => setForm((f) => ({ ...f, provider: v }))}>
                <SelectTrigger id="record-provider" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="MANUAL">Manual</SelectItem><SelectItem value="RAZORPAY">Razorpay</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1"><Label htmlFor="record-reference">Reference</Label><Input id="record-reference" value={form.reference} onChange={(e) => setForm((f) => ({ ...f, reference: e.target.value }))} placeholder="pay_xxx" className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label htmlFor="record-description">Description</Label><Input id="record-description" value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.tenantId || !form.amount} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Record</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
