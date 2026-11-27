"use client"
import { useEffect, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { localDateInput } from "@/lib/client/format"
import { Landmark, Loader2 } from "lucide-react"

export function RuleDialog({ edit, onOpenChange, onDone }: { edit: { key: string; name: string; config: Record<string, unknown> } | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [configText, setConfigText] = useState("")
  const [effectiveFrom, setEffectiveFrom] = useState(() => localDateInput())
  const [jsonError, setJsonError] = useState<string | null>(null)
  const [working, setWorking] = useState(false)

  useEffect(() => {
    if (!edit) return
    queueMicrotask(() => {
      setConfigText(JSON.stringify(edit.config, null, 2))
      setEffectiveFrom(localDateInput())
      setJsonError(null)
    })
  }, [edit])

  if (!edit) return null

  const save = async () => {
    let config: unknown
    try {
      config = JSON.parse(configText)
    } catch {
      setJsonError("Invalid JSON syntax — check quotes, commas, and braces.")
      return
    }
    if (!config || typeof config !== "object" || Array.isArray(config)) {
      setJsonError("Configuration must be a JSON object.")
      return
    }
    setJsonError(null)
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/rules", "POST", { key: edit.key, name: edit.name, config, effectiveFrom })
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
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2"><Landmark className="h-4 w-4 text-primary" />Edit {edit.name} rules</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          <p className="text-xs leading-relaxed text-muted-foreground">Saving creates a <strong>new version</strong> effective from the chosen date — older versions stay as history and runs keep using the set that was in force for their month. Rates are never hardcoded in the engine. Get a payroll compliance review before production use.</p>
          <div className="space-y-1">
            <Label htmlFor="rule-config-json">Configuration (JSON)</Label>
            <textarea
              id="rule-config-json"
              value={configText}
              onChange={(e) => { setConfigText(e.target.value); if (jsonError) setJsonError(null) }}
              rows={10}
              aria-invalid={!!jsonError}
              className="w-full rounded-md border border-border bg-muted/40 p-3 font-mono text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            />
            {jsonError && <p role="alert" className="text-xs font-medium text-rose-600">{jsonError}</p>}
          </div>
          <div className="space-y-1">
            <Label htmlFor="rule-effective-from">Effective from</Label>
            <Input id="rule-effective-from" type="date" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} className="border-border" />
            {/* Payroll applies one rule version to a whole period, so a mid-month date is not honoured until the next period. */}
            <p className="text-xs text-muted-foreground">A rule takes effect from the first payroll period that starts on or after this date — mid-month dates are not split.</p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={save} disabled={working}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save version</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
