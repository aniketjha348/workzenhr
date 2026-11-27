"use client"
import { useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { mutate, ApiClientError } from "@/lib/client/api"
import { Upload, Loader2 } from "lucide-react"

// ---------------- CSV import ----------------
export function ImportDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [csv, setCsv] = useState("")
  const [truncatedNotice, setTruncatedNotice] = useState<string | null>(null)
  const [result, setResult] = useState<{ created: number; failed: number; errors: Array<{ row: number; error: string }> } | null>(null)
  const [working, setWorking] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const submit = async () => {
    setWorking(true)
    setResult(null)
    try {
      const res = await mutate<{ created: number; failed: number; errors: Array<{ row: number; error: string }> }>("/api/v1/tenant/employees/import", "POST", { csv })
      setResult(res)
      if (res.created > 0) { toast.success(`Imported ${res.created} employees`); onDone() }
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Import failed")
    } finally {
      setWorking(false)
    }
  }

  const onFile = async (f: File) => {
    const text = await f.text()
    if (text.length > 200000) {
      setTruncatedNotice(`File is ${text.length.toLocaleString("en-IN")} characters and was truncated to 200,000 characters. Split large files into smaller batches so no rows are lost.`)
      setCsv(text.slice(0, 200000))
    } else {
      setTruncatedNotice(null)
      setCsv(text)
    }
  }

  return (
    <Dialog open={open} onOpenChange={(v) => { if (!v) setTruncatedNotice(null); onOpenChange(v) }}>
      <DialogContent className="sm:max-w-xl">
        <DialogHeader><DialogTitle>Import employees from CSV</DialogTitle></DialogHeader>
        <div className="space-y-3 py-1">
          <p className="text-sm text-muted-foreground">Required columns: <code className="rounded bg-muted px-1 text-xs">firstName,lastName,email,joiningDate</code>. Optional: <code className="rounded bg-muted px-1 text-xs">department,designation,employmentType,workLocation,phone</code></p>
          <div>
            <input ref={fileRef} type="file" accept=".csv,text/csv" className="hidden" onChange={(e) => { const f = e.target.files?.[0]; if (f) onFile(f) }} />
            <Button variant="outline" className="border-border" onClick={() => fileRef.current?.click()}><Upload className="mr-2 h-4 w-4" />Choose CSV file</Button>
          </div>
          {truncatedNotice && (
            <p role="alert" className="rounded-md border border-amber-300 bg-amber-50 p-2.5 text-xs text-amber-900">{truncatedNotice}</p>
          )}
          <textarea
            value={csv}
            onChange={(e) => { setCsv(e.target.value); if (truncatedNotice) setTruncatedNotice(null) }}
            placeholder={"firstName,lastName,email,joiningDate,department\nPriya,Sharma,priya@acme.com,2025-01-15,Engineering"}
            rows={6}
            className="w-full rounded-md border border-border bg-card p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          />
          {result && (
            <div className={`rounded-md p-3 text-sm ring-1 ring-inset ${result.failed === 0 ? "bg-emerald-50 text-emerald-800 ring-emerald-600/20" : "bg-amber-50 text-amber-800 ring-amber-600/20"}`}>
              <p className="font-medium">Created {result.created}, failed {result.failed}</p>
              {result.errors.length > 0 && (
                <div className="custom-scrollbar mt-1.5 max-h-40 space-y-0.5 overflow-y-auto pr-1">
                  {result.errors.map((er, i) => <p key={i} className="text-xs">Row {er.row}: {er.error}</p>)}
                </div>
              )}
            </div>
          )}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Close</Button>
          <Button onClick={submit} disabled={working || !csv.trim()}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Import</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
