"use client";

// Employees directory — CSV import dialog.
// Split from EmployeesPage.tsx (behavior-preserving).
import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { api } from "@/shared/middleware/client-api.client";

const IMPORT_HEADERS = ["firstName", "lastName", "email", "phone", "department", "designation", "joiningDate", "employmentType"];

interface ImportResult {
  created: number;
  failed: { row: number; error: string }[];
}

export function EmployeeImportDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [busy, setBusy] = useState(false);

  // Reset transient state each time the dialog (re)opens — adjust-state-
  // during-render pattern (an effect doing this trips the set-state-in-
  // effect lint rule and flashes the previous import result).
  const [wasOpen, setWasOpen] = useState(open);
  if (open && !wasOpen) {
    setWasOpen(true);
    setFile(null);
    setResult(null);
  } else if (!open && wasOpen) {
    setWasOpen(false);
  }

  function downloadTemplate() {
    const rows = [
      IMPORT_HEADERS.join(","),
      "Priya,Patel,priya.patel@example.com,+91 90000 11111,Engineering,Software Engineer,2026-12-01,FULL_TIME",
      "Rohan,Mehta,rohan.mehta@example.com,,Sales,Sales Executive,2026-12-05,FULL_TIME",
    ];
    const blob = new Blob([rows.join("\n")], { type: "text/csv" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = "employees-template.csv";
    document.body.appendChild(link);
    link.click();
    link.remove();
    const href = link.href;
    window.setTimeout(() => URL.revokeObjectURL(href), 1000);
  }

  async function runImport() {
    if (!file) {
      toast.error("Choose a CSV file first.");
      return;
    }
    setBusy(true);
    try {
      const form = new FormData();
      form.append("file", file);
      const res = await api.postForm<ImportResult>("/api/v1/tenant/employees/import", form);
      setResult(res);
      if (res.failed.length === 0) toast.success(`Imported ${res.created} employee${res.created === 1 ? "" : "s"}`);
      else toast.warning(`${res.created} created, ${res.failed.length} row(s) failed`);
      void qc.invalidateQueries({ queryKey: ["tenant", "employees"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "organization"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "overview"] });
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="rounded-lg">
        <DialogHeader>
          <DialogTitle>Import employees from CSV</DialogTitle>
          <DialogDescription>
            Departments and designations are matched by name. Employee codes are assigned automatically.
          </DialogDescription>
        </DialogHeader>

        {result ? (
          <div className="space-y-3">
            <div className="rounded-lg border bg-muted/40 px-4 py-3">
              <p className="text-sm">
                <span className="font-semibold text-primary">{result.created}</span> employee
                {result.created === 1 ? "" : "s"} created
                {result.failed.length > 0 ? `, ${result.failed.length} row(s) failed` : " — all rows succeeded"}.
              </p>
            </div>
            {result.failed.length > 0 && (
              <div className="max-h-56 overflow-y-auto rounded-lg border">
                <ul className="divide-y text-sm">
                  {result.failed.map((f) => (
                    <li key={f.row} className="flex gap-2 px-3 py-2">
                      <span className="shrink-0 font-mono text-xs text-muted-foreground">row {f.row}</span>
                      <span className="min-w-0 text-danger">{f.error}</span>
                    </li>
                  ))}
                </ul>
              </div>
            )}
            <DialogFooter>
              <Button variant="outline" onClick={() => { setResult(null); setFile(null); }}>Import another file</Button>
              <Button onClick={() => onOpenChange(false)}>Done</Button>
            </DialogFooter>
          </div>
        ) : (
          <>
            <div className="space-y-3">
              <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
                <div className="min-w-0">
                  <p className="text-sm font-medium">Template</p>
                  <p className="text-xs text-muted-foreground">Start from a file with the expected headers and sample rows.</p>
                </div>
                <Button variant="outline" size="sm" className="shrink-0" onClick={downloadTemplate}>
                  <Download className="mr-1.5 h-3.5 w-3.5" /> Download
                </Button>
              </div>
              <div>
                <p className="mb-1.5 text-xs font-medium text-muted-foreground">Expected headers</p>
                <div className="flex flex-wrap gap-1.5">
                  {IMPORT_HEADERS.map((h) => (
                    <Badge key={h} variant="outline" className="font-mono text-xs">{h}</Badge>
                  ))}
                </div>
                <p className="mt-2 text-xs text-muted-foreground">
                  Only firstName, lastName and joiningDate are required. Max 2 MB per file.
                </p>
              </div>
              <div className="space-y-1.5">
                <Label htmlFor={`emp-import-file`}>Choose CSV file</Label>
                <Input
                  id="emp-import-file"
                  type="file"
                  accept=".csv,text/csv"
                  onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                />
              </div>
            </div>
            <DialogFooter>
              <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
              <Button onClick={runImport} disabled={busy || !file}>
                {busy ? "Importing…" : "Import"}
              </Button>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
