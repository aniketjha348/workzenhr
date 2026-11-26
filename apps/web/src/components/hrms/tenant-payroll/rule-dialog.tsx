"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Landmark, Loader2 } from "lucide-react"

export function RuleDialog({ edit, onOpenChange, onDone }: { edit: { key: string; name: string; config: Record<string, unknown> } | null; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [configText, setConfigText] = useState("")
  const [effectiveFrom, setEffectiveFrom] = useState(new Date().toISOString().slice(0, 10))
  const [working, setWorking] = useState(false)
  const [lastKey, setLastKey] = useState<string | null>(null)
  if (edit && edit.key !== lastKey) {
    setLastKey(edit.key)
    setConfigText(JSON.stringify(edit.config, null, 2))
  }
  if (!edit) return null

  const save = async () => {
    setWorking(true)
    try {
      const config = JSON.parse(configText)
      const res = await mutate<{ message: string }>("/api/v1/tenant/payroll/rules", "POST", { key: edit.key, name: edit.name, config, effectiveFrom })
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      if (e instanceof ApiClientError) toast.error(e.message)
      else if (e instanceof SyntaxError) toast.error("Invalid JSON in configuration")
      else toast.error("Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2"><Landmark className="h-4 w-4 text-emerald-700" />Edit {edit.name} rules</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          <p className="text-xs leading-relaxed text-stone-500">Saving creates a <strong>new version</strong> effective from the chosen date — older versions stay as history and runs keep using the set that was in force for their month. Rates are never hardcoded in the engine. Get a payroll compliance review before production use.</p>
          <div className="space-y-1"><Label>Configuration (JSON)</Label>
            <textarea value={configText} onChange={(e) => setConfigText(e.target.value)} rows={10}
              className="w-full rounded-md border border-stone-200 bg-stone-50 p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600" />
          </div>
          <div className="space-y-1"><Label>Effective from</Label><Input type="date" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} className="border-stone-200" />
            {/* Payroll applies one rule version to a whole period, so a mid-month date is not honoured until the next period. */}
            <p className="text-xs text-stone-500">A rule takes effect from the first payroll period that starts on or after this date — mid-month dates are not split.</p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={save} disabled={working} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save version</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
