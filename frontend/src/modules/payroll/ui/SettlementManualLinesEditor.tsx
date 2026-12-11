"use client";

// Payroll — manual settlement lines editor for FINAL_SETTLEMENT run
// creation (slice F19). Backend contract (V6
// `SettlementManualLinesImportController`, verified landed): POST
// /api/v1/tenant/payroll/runs/settlement-lines/import-csv consumes
// text/csv (or text/plain) raw CSV text and returns
// { lines, errors[{row,field,message}], imported } — valid lines are
// attached verbatim, row errors are shown (amber) without blocking
// creation. Lines are either imported, added one-by-one below, or both;
// the owning dialog sends them only for FINAL_SETTLEMENT runs.

import { useMemo, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type {
  ManualSettlementLineDTO,
  SettlementManualLineImportErrorDTO,
  SettlementManualLinesImportResultDTO,
} from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

/** V6 CSV import transform endpoint (raw CSV text body). */
export const SETTLEMENT_LINES_IMPORT_CSV_PATH =
  "/api/v1/tenant/payroll/runs/settlement-lines/import-csv";

type AmountKey = Exclude<keyof ManualSettlementLineDTO, "employeeId">;

const AMOUNT_FIELDS: { key: AmountKey; label: string }[] = [
  { key: "noticePay", label: "Notice pay" },
  { key: "gratuity", label: "Gratuity" },
  { key: "reimbursement", label: "Reimbursement" },
  { key: "advances", label: "Advances" },
  { key: "otherCredits", label: "Other credits" },
  { key: "recoveries", label: "Recoveries" },
  { key: "statutoryDeductions", label: "Statutory deductions" },
];

const EMPTY_AMOUNT_FORM: Record<AmountKey, string> = {
  noticePay: "",
  gratuity: "",
  reimbursement: "",
  advances: "",
  otherCredits: "",
  recoveries: "",
  statutoryDeductions: "",
};

const EMPTY_OPTIONS: EmployeeOptionDTO[] = [];

/** Reads a picked file as text via FileReader (no new deps). */
function readFileAsText(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(typeof reader.result === "string" ? reader.result : "");
    reader.onerror = () => reject(reader.error ?? new Error("Could not read the selected file."));
    reader.readAsText(file);
  });
}

/**
 * POSTs the raw CSV text. Deliberately NOT `api.post`: that helper
 * JSON-stringifies the body and forces `application/json`, which would
 * mangle the text-body contract. Mirrors the shared client's CSRF
 * double-submit + same-origin credentials and its {success,data}
 * envelope unwrapping. The V6 controller consumes text/csv (and
 * text/plain), so a single text/csv POST matches the landed contract.
 */
async function postSettlementLinesCsv(text: string): Promise<SettlementManualLinesImportResultDTO> {
  const headers: Record<string, string> = { "Content-Type": "text/csv" };
  const csrf = document.cookie
    .split(";")
    .map((part) => part.trim())
    .find((part) => part.startsWith("workzenhr_csrf="));
  if (csrf) headers["X-CSRF-Token"] = decodeURIComponent(csrf.slice("workzenhr_csrf=".length));
  const res = await fetch(SETTLEMENT_LINES_IMPORT_CSV_PATH, {
    method: "POST",
    headers,
    body: text,
    credentials: "same-origin",
  });

  const raw = await res.text();
  let json: unknown = null;
  try {
    json = raw ? (JSON.parse(raw) as unknown) : null;
  } catch {
    json = null;
  }
  if (!res.ok) {
    const obj = (json && typeof json === "object" ? json : {}) as Record<string, unknown>;
    const errorObj = (obj.error && typeof obj.error === "object" ? obj.error : {}) as Record<string, unknown>;
    const message =
      (typeof obj.error === "string" && obj.error) ||
      (typeof errorObj.message === "string" && errorObj.message) ||
      (typeof obj.message === "string" && obj.message) ||
      `CSV import failed (${res.status}).`;
    throw new Error(message);
  }
  const payload =
    json && typeof json === "object" && "success" in json && "data" in (json as Record<string, unknown>)
      ? (json as unknown as { data: unknown }).data
      : json;
  return normalizeImportResult(payload);
}

/** Tolerates the described {lines, errors, imported} shape plus nulls. */
function normalizeImportResult(payload: unknown): SettlementManualLinesImportResultDTO {
  if (!payload || typeof payload !== "object") {
    return { lines: [], errors: [], imported: 0 };
  }
  const obj = payload as Record<string, unknown>;
  const lines = Array.isArray(obj.lines) ? (obj.lines as ManualSettlementLineDTO[]) : [];
  const errors = Array.isArray(obj.errors) ? (obj.errors as SettlementManualLineImportErrorDTO[]) : [];
  const imported = typeof obj.imported === "number" ? obj.imported : lines.length;
  return { lines, errors, imported };
}

/**
 * Merges imported lines into the attached set keyed by employeeId: an
 * employee already present (earlier import / manual add) is replaced by
 * the newly imported line, and duplicates within one import collapse to
 * the last row — the create endpoint rejects duplicate employees.
 */
function mergeImportedLines(
  existing: ManualSettlementLineDTO[],
  imported: ManualSettlementLineDTO[],
): ManualSettlementLineDTO[] {
  const byEmployee = new Map(existing.map((l) => [l.employeeId, l]));
  for (const line of imported) {
    if (line?.employeeId) byEmployee.set(line.employeeId, line);
  }
  return [...byEmployee.values()];
}

export function SettlementManualLinesEditor({
  lines,
  onChange,
}: {
  lines: ManualSettlementLineDTO[];
  onChange: (lines: ManualSettlementLineDTO[]) => void;
}) {
  const fileRef = useRef<HTMLInputElement | null>(null);
  const [importing, setImporting] = useState(false);
  const [fileName, setFileName] = useState<string | null>(null);
  const [importError, setImportError] = useState<string | null>(null);
  const [importErrors, setImportErrors] = useState<SettlementManualLineImportErrorDTO[]>([]);
  // Manual add-line mini form (same employee picker as PayrollLopInputs).
  const [employeeId, setEmployeeId] = useState("");
  const [amounts, setAmounts] = useState<Record<AmountKey, string>>(EMPTY_AMOUNT_FORM);
  const [manualError, setManualError] = useState<string | null>(null);

  // Shared cache entry with PayrollLopInputs (also mounted in this dialog).
  const { data, isLoading: optionsLoading, isError: optionsError, refetch: refetchOptions } = useQuery({
    queryKey: ["payroll", "lop-employee-options"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
  });
  const options = useMemo(() => data?.rows ?? EMPTY_OPTIONS, [data]);
  const nameById = useMemo(
    () => new Map(options.map((o) => [o.id, `${o.name} (${o.employeeCode})`])),
    [options],
  );
  const usedIds = useMemo(() => new Set(lines.map((l) => l.employeeId)), [lines]);

  const onFile = async (file: File | undefined) => {
    if (!file) return;
    setFileName(file.name);
    setImporting(true);
    setImportError(null);
    try {
      const text = await readFileAsText(file);
      const result = await postSettlementLinesCsv(text);
      // Partial success: valid lines attach even when errors are present.
      onChange(mergeImportedLines(lines, result.lines));
      setImportErrors(result.errors);
    } catch (err) {
      setImportError((err as Error).message);
      setImportErrors([]);
    } finally {
      setImporting(false);
    }
  };

  const clearAll = () => {
    onChange([]);
    setImportErrors([]);
    setImportError(null);
    setFileName(null);
  };

  const addManualLine = () => {
    if (!employeeId) {
      setManualError("Pick an employee first.");
      return;
    }
    if (usedIds.has(employeeId)) {
      setManualError("That employee already has a settlement line — remove it first.");
      return;
    }
    const line: ManualSettlementLineDTO = { employeeId };
    let supplied = 0;
    for (const { key, label } of AMOUNT_FIELDS) {
      const raw = amounts[key].trim();
      if (!raw) continue;
      const value = Number(raw);
      if (Number.isNaN(value) || value < 0) {
        setManualError(`${label} must be a number of 0 or more.`);
        return;
      }
      line[key] = value;
      supplied += 1;
    }
    if (supplied === 0) {
      setManualError("Enter at least one amount for this line.");
      return;
    }
    setManualError(null);
    onChange([...lines, line]);
    setEmployeeId("");
    setAmounts(EMPTY_AMOUNT_FORM);
  };

  const formatAmount = (value: number | null | undefined) =>
    value === null || value === undefined ? "—" : inr(value);

  return (
    <div className="space-y-2 border-t pt-3">
      <div className="flex items-center justify-between">
        <Label>Manual settlement lines (optional)</Label>
        {lines.length > 0 && (
          <Button type="button" variant="ghost" size="sm" className="h-7 px-2 text-xs" onClick={clearAll}>
            Clear all
          </Button>
        )}
      </div>
      <p className="text-xs text-muted-foreground">
        HR-supplied amounts for this final settlement. Import a CSV of per-employee
        amounts — valid rows are attached below; fix or skip any rows listed, you can
        still create the run with the valid lines. Columns:{" "}
        <code>employeeId</code> (required) plus any of{" "}
        <code>noticePay, gratuity, reimbursement, advances, otherCredits, recoveries, statutoryDeductions</code>.
      </p>

      <input
        ref={fileRef}
        type="file"
        accept=".csv,text/csv"
        className="hidden"
        aria-label="Choose settlement lines CSV file"
        onChange={(e) => {
          const file = e.target.files?.[0];
          // Reset so picking the same file again re-triggers the import.
          e.target.value = "";
          void onFile(file);
        }}
      />
      <div className="flex items-center gap-2">
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={importing}
          onClick={() => fileRef.current?.click()}
        >
          {importing ? "Importing…" : "Choose CSV file"}
        </Button>
        {fileName && <span className="min-w-0 truncate text-xs text-muted-foreground">{fileName}</span>}
        {lines.length > 0 && (
          <span className="text-xs text-muted-foreground">
            {lines.length} line(s) attached
          </span>
        )}
      </div>
      {importError && <p className="text-xs text-danger dark:text-danger">{importError}</p>}

      {importErrors.length > 0 && (
        <div className="space-y-1 rounded-md border border-warning/30 bg-warning-subtle px-2.5 py-2 text-xs text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
          <p className="font-medium">
            {importErrors.length} row(s) skipped — the valid lines above are attached and
            the run can still be created, or clear them and import again.
          </p>
          <ul className="list-disc space-y-0.5 pl-4">
            {importErrors.map((err, i) => (
              <li key={`${err.row}-${err.field ?? ""}-${i}`}>
                Row {err.row}
                {err.field ? `: ${err.field}` : ""} — {err.message}
              </li>
            ))}
          </ul>
        </div>
      )}

      {lines.length > 0 && (
        <div className="max-h-56 overflow-auto rounded-md border">
          <table className="w-full text-xs">
            <thead>
              <tr className="border-b bg-muted/40 text-left text-muted-foreground">
                <th className="px-2.5 py-1.5 font-medium">Employee</th>
                {AMOUNT_FIELDS.map((f) => (
                  <th key={f.key} className="px-2.5 py-1.5 text-right font-medium">{f.label}</th>
                ))}
                <th className="px-2.5 py-1.5" aria-label="Remove" />
              </tr>
            </thead>
            <tbody>
              {lines.map((line) => (
                <tr key={line.employeeId} className="border-b last:border-0">
                  <td className="px-2.5 py-1.5">
                    {nameById.get(line.employeeId) ?? (
                      <span className="break-all font-mono">{line.employeeId}</span>
                    )}
                  </td>
                  {AMOUNT_FIELDS.map((f) => (
                    <td key={f.key} className="px-2.5 py-1.5 text-right tabular-nums">
                      {formatAmount(line[f.key])}
                    </td>
                  ))}
                  <td className="px-2.5 py-1.5 text-right">
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-6 w-6 p-0"
                      aria-label={`Remove settlement line for ${nameById.get(line.employeeId) ?? line.employeeId}`}
                      onClick={() => onChange(lines.filter((l) => l.employeeId !== line.employeeId))}
                    >
                      <X className="h-3.5 w-3.5" />
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div className="space-y-2 border-t pt-3">
        <div className="space-y-1.5">
          <Label id="settlement-line-employee-label">Add a line manually</Label>
          <Select value={employeeId} onValueChange={setEmployeeId} disabled={optionsError}>
            <SelectTrigger
              id="settlement-line-employee"
              aria-labelledby="settlement-line-employee-label"
              className="w-full"
            >
              <SelectValue placeholder={optionsError ? "Employees unavailable" : optionsLoading ? "Loading…" : "Select employee"} />
            </SelectTrigger>
            <SelectContent>
              {options
                .filter((o) => !usedIds.has(o.id))
                .map((o) => (
                  <SelectItem key={o.id} value={o.id}>
                    {o.name} ({o.employeeCode})
                  </SelectItem>
                ))}
            </SelectContent>
          </Select>
        </div>
        <div className="grid grid-cols-2 gap-2">
          {AMOUNT_FIELDS.map(({ key, label }) => (
            <div key={key} className="space-y-1.5">
              <Label htmlFor={`settlement-line-${key}`}>{label}</Label>
              <Input
                id={`settlement-line-${key}`}
                type="number"
                min="0"
                step="any"
                value={amounts[key]}
                onChange={(e) => setAmounts({ ...amounts, [key]: e.target.value })}
                placeholder="Optional"
              />
            </div>
          ))}
        </div>
        <div className="flex justify-end">
          <Button type="button" variant="outline" size="sm" onClick={addManualLine}>
            <Plus className="mr-1 h-3.5 w-3.5" /> Add line
          </Button>
        </div>
        {optionsError && (
          <p role="alert" className="text-xs text-destructive">
            Couldn&apos;t load employees.{" "}
            <button type="button" className="underline" onClick={() => void refetchOptions()}>
              Try again
            </button>
          </p>
        )}
        {manualError && <p className="text-xs text-danger dark:text-danger">{manualError}</p>}
      </div>
    </div>
  );
}
