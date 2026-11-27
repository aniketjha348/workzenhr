import { useState } from "react"
import { CalendarCheck, Video } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { NativeSelect } from "@/components/ui/native-select"
import { scrollToSection } from "./scroll"

const DEMO_FORM_INITIAL = {
  name: "",
  email: "",
  phone: "",
  orgName: "",
  teamSize: "16-50 employees",
  slot: "This Week (Flexible)",
}

export function useDemoDialog() {
  const [demoOpen, setDemoOpen] = useState(false)
  const [demoSubmitting, setDemoSubmitting] = useState(false)
  const [demoSuccess, setDemoSuccess] = useState(false)
  const [demoError, setDemoError] = useState<string | null>(null)
  const [demoForm, setDemoForm] = useState(DEMO_FORM_INITIAL)

  const handleBookDemo = async (e: React.FormEvent) => {
    e.preventDefault()
    setDemoSubmitting(true)
    setDemoError(null)
    try {
      const res = await fetch("/api/v1/auth/demo-request", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(demoForm),
      })
      if (!res.ok) throw new Error(`Request failed with status ${res.status}`)
      setDemoSuccess(true)
    } catch {
      setDemoError("We could not record your request. Please try again or email support@workzenhr.in.")
    } finally {
      setDemoSubmitting(false)
    }
  }

  return {
    demoOpen,
    setDemoOpen,
    demoSubmitting,
    demoSuccess,
    setDemoSuccess,
    demoError,
    demoForm,
    setDemoForm,
    handleBookDemo,
  }
}

export type DemoDialogState = ReturnType<typeof useDemoDialog>

export function DemoDialog({
  state,
  navigate,
}: {
  state: DemoDialogState
  navigate: (to: string) => void
}) {
  const {
    demoOpen,
    setDemoOpen,
    demoSubmitting,
    demoSuccess,
    demoError,
    demoForm,
    setDemoForm,
    handleBookDemo,
  } = state

  return (
    <Dialog open={demoOpen} onOpenChange={setDemoOpen}>
      <DialogContent className="sm:max-w-md">
        {demoSuccess ? (
          <div className="space-y-4 py-6 text-center">
            <DialogTitle className="sr-only">Demo request received</DialogTitle>
            <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-emerald-100 ring-8 ring-emerald-50">
              <CalendarCheck className="h-7 w-7 text-emerald-700" />
            </div>
            <div>
              <h2 className="text-lg font-bold text-stone-900">Demo request received</h2>
              <p className="mx-auto mt-1 max-w-sm text-xs leading-relaxed text-stone-600">
                Thank you, <strong>{demoForm.name}</strong>. Your demo request for <strong>{demoForm.orgName}</strong> has been recorded ({demoForm.phone.trim().startsWith("+") ? demoForm.phone.trim() : `+91 ${demoForm.phone.trim()}`}). Preferred slot: {demoForm.slot}.
              </p>
            </div>
            <div className="flex flex-col gap-2 pt-2">
              <Button
                className="marketing-cta marketing-primary rounded-full"
                onClick={() => {
                  setDemoOpen(false)
                  scrollToSection("features")
                }}
              >
                Explore Interactive Preview Now
              </Button>
              <Button variant="ghost" size="sm" onClick={() => setDemoOpen(false)}>
                Close
              </Button>
            </div>
          </div>
        ) : (
          <form onSubmit={handleBookDemo} className="space-y-4">
            <DialogHeader>
              <div className="flex items-center gap-2 text-xs font-medium text-emerald-800">
                <Video className="h-4 w-4" /> 1-on-1 Product Walkthrough
              </div>
              <DialogTitle className="text-xl font-bold text-stone-900">
                Book a demo of WorkZen
              </DialogTitle>
              <DialogDescription className="text-xs text-stone-500">
                Tell us what you would like to see and when you are free. Our team will confirm a slot with you.
              </DialogDescription>
            </DialogHeader>

            {demoError && (
              <p role="alert" className="rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{demoError}</p>
            )}

            <div className="space-y-3 py-1">
              <div className="grid grid-cols-2 gap-2.5">
                <div className="space-y-1">
                  <Label htmlFor="demo-name" className="text-xs font-semibold text-stone-700">Your Name</Label>
                  <Input
                    id="demo-name"
                    required
                    value={demoForm.name}
                    onChange={(e) => setDemoForm((f) => ({ ...f, name: e.target.value }))}
                    placeholder="Aarav Mehta"
                    autoComplete="name"
                    className="h-9 text-xs"
                  />
                </div>
                <div className="space-y-1">
                  <Label htmlFor="demo-company" className="text-xs font-semibold text-stone-700">Company Name</Label>
                  <Input
                    id="demo-company"
                    required
                    value={demoForm.orgName}
                    onChange={(e) => setDemoForm((f) => ({ ...f, orgName: e.target.value }))}
                    placeholder="Acme Tech"
                    autoComplete="organization"
                    className="h-9 text-xs"
                  />
                </div>
              </div>

              <div className="space-y-1">
                <Label htmlFor="demo-email" className="text-xs font-semibold text-stone-700">Work Email</Label>
                <Input
                  id="demo-email"
                  required
                  type="email"
                  value={demoForm.email}
                  onChange={(e) => setDemoForm((f) => ({ ...f, email: e.target.value }))}
                  placeholder="aarav@acme.com"
                  autoComplete="email"
                  spellCheck={false}
                  className="h-9 text-xs"
                />
              </div>

              <div className="space-y-1">
                <Label htmlFor="demo-phone" className="text-xs font-semibold text-stone-700">Mobile Phone Number</Label>
                <div className="flex items-center">
                  <span id="demo-phone-prefix" className="flex h-9 items-center rounded-l-md border border-r-0 border-stone-200 bg-stone-50 px-2.5 text-xs font-semibold text-stone-600">
                    IN +91
                  </span>
                  <Input
                    id="demo-phone"
                    aria-describedby="demo-phone-prefix"
                    required
                    type="tel"
                    value={demoForm.phone}
                    onChange={(e) =>
                      setDemoForm((f) => ({ ...f, phone: e.target.value.replace(/[^0-9]/g, "").slice(0, 10) }))
                    }
                    placeholder="99914 88166"
                    autoComplete="tel"
                    className="h-9 rounded-l-none text-xs"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-2.5">
                <div className="space-y-1">
                  <Label htmlFor="demo-team-size" className="text-xs font-semibold text-stone-700">Team Size</Label>
                  <NativeSelect
                    id="demo-team-size"
                    value={demoForm.teamSize}
                    onChange={(e) => setDemoForm((f) => ({ ...f, teamSize: e.target.value }))}
                    className="h-9 px-2.5 py-1.5"
                  >
                    <option value="1-15 employees">1–15 employees</option>
                    <option value="16-50 employees">16–50 employees</option>
                    <option value="51-200 employees">51–200 employees</option>
                    <option value="200+ employees">200+ employees</option>
                  </NativeSelect>
                </div>
                <div className="space-y-1">
                  <Label htmlFor="demo-slot" className="text-xs font-semibold text-stone-700">Preferred slot (subject to confirmation)</Label>
                  <NativeSelect
                    id="demo-slot"
                    value={demoForm.slot}
                    onChange={(e) => setDemoForm((f) => ({ ...f, slot: e.target.value }))}
                    className="h-9 px-2.5 py-1.5"
                  >
                    <option value="This Week (Flexible)">Flexible this week</option>
                    <option value="Morning (IST)">Morning (IST)</option>
                    <option value="Afternoon (IST)">Afternoon (IST)</option>
                  </NativeSelect>
                </div>
              </div>
            </div>

            <Button
              type="submit"
              disabled={demoSubmitting || !demoForm.name || !demoForm.email || demoForm.phone.length < 10}
              className="marketing-cta marketing-primary h-10 w-full rounded-full font-medium"
            >
              {demoSubmitting ? "Sending request…" : "Book a Demo"}
            </Button>
          </form>
        )}
      </DialogContent>
    </Dialog>
  )
}
