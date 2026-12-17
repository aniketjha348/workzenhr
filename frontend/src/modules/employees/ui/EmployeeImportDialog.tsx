"use client";

// Employees directory — CSV import dialog.
// Split from EmployeesPage.tsx (behavior-preserving).
import { useEffect, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { api } from "@/shared/middleware/client-api.client";
import {
  checkEmployeeCsv,
  formatFileSize,
  IMPORT_HEADERS,
  MAX_IMPORT_BYTES,
  MAX_IMPORT_ROWS,
  type EmployeeCsvCheck,
} from "./employee-import-validation";

interface ImportResult {
  created: number;
  failed: { row: number; error: string }[];
}

export function EmployeeImportDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [fileCheck, setFileCheck] = useState<EmployeeCsvCheck | null>(null);
  const [checking, setChecking] = useState(false);
  const checkVersion = useRef(0);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [busy, setBusy] = useState(false);

  // Reset transient state each time the dialog (re)opens — adjust-state-
  // during-render pattern (an effect doing this trips the set-state-in-
  // effect lint rule and flashes the previous import result).
  const [wasOpen, setWasOpen] = useState(open);
  if (open && !wasOpen) {
    setWasOpen(true);
    setFile(null);
    setFileError(null);
    setFileCheck(null);
    setChecking(false);
    setResult(null);
  } else if (!open && wasOpen) {
    setWasOpen(false);
  }

  // Invalidate any in-flight CSV read whenever the dialog opens or closes so a
  // stale check from a previous selection can never land on the new view.
  useEffect(() => {
    checkVersion.current += 1;
  }, [open]);

  async function onFileChange(next: File | null) {
    const version = checkVersion.current + 1;
    checkVersion.current = version;
    setFile(next);
    setResult(null);
    setFileError(null);
    setFileCheck(null);
    setChecking(false);
    if (!next) return;
    if (next.size > MAX_IMPORT_BYTES) {
      setFileError(
        `"${next.name}" is ${formatFileSize(next.size)}. Files must be 2 MB or smaller — split the sheet and import it in batches.`,
      );
      return;
    }
    if (next.size === 0) {
      setFileError(`"${next.name}" is empty. Choose a CSV with a header row and at least one employee.`);
      return;
    }
    setChecking(true);
    try {
      const text = await next.text();
      if (version !== checkVersion.current) return;
      setFileCheck(checkEmployeeCsv(text));
    } catch {
      if (version !== checkVersion.current) return;
      setFileError("Could not read that file. Re-save it as CSV (UTF-8) and try again.");
    } finally {
      if (version === checkVersion.current) setChecking(false);
    }
  }

  const headerError =
    fileCheck && fileCheck.missingRequired.length > 0
      ? `Missing required column(s): ${fileCheck.missingRequired.join(", ")}. Add them to the header row before importing.`
      : null;
  const rowError =
    fileCheck && fileCheck.rowLimitExceeded
      ? `${fileCheck.rowCount} data rows detected — imports are limited to ${MAX_IMPORT_ROWS} rows per file.`
      : null;
  const emptyError =
    fileCheck && fileCheck.hasHeaderRow && fileCheck.rowCount === 0
      ? "No data rows found below the header row."
      : null;
  const blockingError = fileError ?? headerError ?? rowError ?? emptyError;
  const canImport = !!file && !!fileCheck && !checking && !blockingError;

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
    if (blockingError) {
      toast.error(blockingError);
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
              <Button
                variant="outline"
                onClick={() => {
                  checkVersion.current += 1;
                  setResult(null);
                  setFile(null);
                  setFileError(null);
                  setFileCheck(null);
                  setChecking(false);
                }}
              >
                Import another file
              </Button>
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
                  aria-invalid={blockingError ? true : undefined}
                  aria-describedby={blockingError ? "emp-import-file-error" : undefined}
                  onChange={(e) => {
                    void onFileChange(e.target.files?.[0] ?? null);
                  }}
                />
                {checking && (
                  <p role="status" aria-live="polite" className="text-xs text-muted-foreground">
                    Checking “{file?.name}”…
                  </p>
                )}
                {blockingError && (
                  <p id="emp-import-file-error" role="alert" className="text-xs text-danger">
                    {blockingError}
                  </p>
                )}
                {file && fileCheck && !blockingError && !checking && (
                  <p role="status" aria-live="polite" className="text-xs text-muted-foreground">
                    {fileCheck.rowCount} employee row{fileCheck.rowCount === 1 ? "" : "s"} ready to import
                    {fileCheck.missingOptional.length > 0
                      ? ` · optional columns not mapped: ${fileCheck.missingOptional.join(", ")}`
                      : ""}
                    .
                  </p>
                )}
              </div>
            </div>
            <DialogFooter>
              <Button variant="outline" onClick={() => onOpenChange(false)}>
                Cancel
              </Button>
              <Button onClick={runImport} disabled={busy || !canImport}>
                {busy ? "Importing…" : "Import"}
              </Button>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
