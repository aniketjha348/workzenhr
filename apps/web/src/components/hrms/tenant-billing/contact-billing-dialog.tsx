"use client"

import { useState } from "react"
import { CalendarCheck, Loader2, Mail } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { NativeSelect } from "@/components/ui/native-select"
import { mutate, ApiClientError } from "@/lib/client/api"

export interface ContactBillingTarget {
  planName: string
  cycle: "MONTHLY" | "ANNUAL"
  seats: number
  estimatedTotalInr: number
}

export function ContactBillingDialog({
  target,
  defaultName,
  defaultEmail,
  defaultOrgName,
  onClose,
}: {
  target: ContactBillingTarget | null
  defaultName: string
  defaultEmail: string
  defaultOrgName: string
  onClose: () => void
}) {
  const [name, setName] = useState(defaultName)
  const [email, setEmail] = useState(defaultEmail)
  const [phone, setPhone] = useState("")
  const [orgName, setOrgName] = useState(defaultOrgName)
  const [slot, setSlot] = useState("This Week (Flexible)")
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState(false)

  const handleOpenChange = (open: boolean) => {
    if (!open && !submitting) {
      setDone(false)
      setError(null)
      onClose()
    }
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!target) return
    setSubmitting(true)
    setError(null)
    try {
      await mutate("/api/v1/auth/demo-request", "POST", {
        name: name.trim(),
        email: email.trim(),
        phone: phone.trim(),
        orgName: orgName.trim(),
        teamSize: `${target.seats} employees`,
        slot: `${target.planName} (${target.cycle}) · ${slot}`,
      })
      setDone(true)
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Could not submit your request. Please try again.")
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Dialog open={!!target} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-md">
        {done ? (
          <div className="space-y-4 py-6 text-center">
            <DialogTitle className="sr-only">Billing request received</DialogTitle>
            <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-emerald-100 ring-8 ring-emerald-50">
              <CalendarCheck className="h-7 w-7 text-emerald-700" aria-hidden />
            </div>
            <div>
              <h2 className="text-lg font-bold text-stone-900">Request received</h2>
              <p className="mx-auto mt-1 max-w-sm text-xs leading-relaxed text-stone-600">
                Thank you, <strong>{name}</strong>. Our team has received your{" "}
                <strong>
                  {target?.planName} ({target?.cycle === "ANNUAL" ? "Annual" : "Monthly"})
                </strong>{" "}
                request for <strong>{target?.seats}</strong> employee{target?.seats === 1 ? "" : "s"} and will contact you at{" "}
                <strong>{phone.trim().startsWith("+") ? phone.trim() : `+91 ${phone.trim()}`}</strong>.
              </p>
            </div>
            <Button
              type="button"
              className="w-full bg-emerald-700 text-white hover:bg-emerald-800"
              onClick={() => handleOpenChange(false)}
            >
              Done
            </Button>
          </div>
        ) : (
          <>
            <DialogHeader>
              <DialogTitle className="flex items-center gap-2 text-base">
                <Mail className="h-4 w-4 text-emerald-700" aria-hidden />
                Request {target?.cycle === "ANNUAL" ? "annual" : "direct"} billing
              </DialogTitle>
              <DialogDescription className="text-xs text-stone-500">
                {target
                  ? `${target.planName} (${target.cycle === "ANNUAL" ? "Annual" : "Monthly"}) · ${target.seats} seat${target.seats === 1 ? "" : "s"} · Est. ₹${target.estimatedTotalInr.toLocaleString("en-IN")} (incl. GST)`
                  : "Share your contact details and we will reach out to set up your plan."}
              </DialogDescription>
            </DialogHeader>
            <form onSubmit={handleSubmit} className="space-y-3 pt-1">
              {error && (
                <div role="alert" className="rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
                  {error}
                </div>
              )}
              <div className="space-y-1.5">
                <Label htmlFor="cb-name" className="text-xs">Full name</Label>
                <Input id="cb-name" required value={name} onChange={(e) => setName(e.target.value)} placeholder="Your name" />
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <Label htmlFor="cb-email" className="text-xs">Work email</Label>
                  <Input id="cb-email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@company.in" />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="cb-phone" className="text-xs">Phone / WhatsApp</Label>
                  <Input id="cb-phone" type="tel" required value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+91 98765 43210" />
                </div>
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <Label htmlFor="cb-org" className="text-xs">Company name</Label>
                  <Input id="cb-org" required value={orgName} onChange={(e) => setOrgName(e.target.value)} placeholder="Company name" />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="cb-slot" className="text-xs">Preferred callback</Label>
                  <NativeSelect id="cb-slot" value={slot} onChange={(e) => setSlot(e.target.value)}>
                    <option value="This Week (Flexible)">This Week (Flexible)</option>
                    <option value="Morning (10 AM - 1 PM IST)">Morning (10 AM - 1 PM IST)</option>
                    <option value="Afternoon (2 PM - 6 PM IST)">Afternoon (2 PM - 6 PM IST)</option>
                  </NativeSelect>
                </div>
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <Button type="button" variant="outline" onClick={() => handleOpenChange(false)} disabled={submitting}>
                  Cancel
                </Button>
                <Button type="submit" disabled={submitting} className="bg-emerald-700 text-white hover:bg-emerald-800">
                  {submitting && <Loader2 className="mr-1.5 h-3.5 w-3.5 animate-spin" aria-hidden />}
                  Submit request
                </Button>
              </div>
            </form>
          </>
        )}
      </DialogContent>
    </Dialog>
  )
}
