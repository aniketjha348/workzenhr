"use client";

// Payroll — per-employee LOP (loss of pay) inputs (Wave AE), bulk-editable
// and importable (issue #106).
//
// Shared by the new-run dialog, the run-detail recalculate flow and the
// pre-flight checks panel. Values are sent as employeeLopDays
// { employeeId: days } — the manual map replaces the attendance feed per
// employee (backend rule, never adds).
//
// Import format: one employee per line, `employeeCode,days` (also accepts
// id or name; comma, semicolon, tab or whitespace separator). Header lines
// and `#` comments are ignored. The parser is exported and unit-tested.

import { useMemo, useRef, useState } from "react";
import { Plus, Upload, X } from "lucide-react";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

export interface LopEntry {
  employeeId: string;
  days: string;
}

export interface LopImportResult {
  entries: LopEntry[];
  errors: string[];
}

const EMPTY_OPTIONS: EmployeeOptionDTO[] = [];
const MAX_LOP_DAYS = 31;

function isValidDays(value: string): boolean {
  const parsed = Number(value);
  return value.trim() !== "" && !Number.isNaN(parsed) && parsed >= 0 && parsed <= MAX_LOP_DAYS;
}

/**
 * Parse a bulk LOP block. Each non-empty, non-comment line is
 * `<employee>,<days>` where employee matches an id, code or name
 * (case-insensitive) and days is 0–31 (fractions allowed). Header lines such
 * as "employeeCode,days" are skipped. Unknown/duplicate/invalid lines are
 * reported with their line number and never guessed.
 */
export function parseLopImport(text: string, options: EmployeeOptionDTO[]): LopImportResult {
  const entries: LopEntry[] = [];
  const errors: string[] = [];
  const seen = new Set<string>();
  const lines = text.split(/\r?\n/);
  lines.forEach((rawLine, index) => {
    const lineNumber = index + 1;
    const line = rawLine.trim();
    if (!line || line.startsWith("#")) return;
    const match = line.match(/^(.+?)[,;\t ]+([0-9]+(?:\.[0-9]+)?)$/);
    if (!match) {
      // Tolerate a header row ("employeeCode,days") wherever it appears.
      if (/employee|code|days/i.test(line)) return;
      errors.push(`Line ${lineNumber}: expected "employee, days" (e.g. EMP001, 2).`);
      return;
    }
    const token = match[1].trim().replace(/^"|"$/g, "");
    const days = match[2];
    if (!isValidDays(days)) {
      errors.push(`Line ${lineNumber}: LOP days must be between 0 and ${MAX_LOP_DAYS}.`);
      return;
    }
    const normalized = token.toLowerCase();
    const employee = options.find(
      (option) =>
        option.id === token ||
        (option.employeeCode ?? "").toLowerCase() === normalized ||
        (option.name ?? "").toLowerCase() === normalized,
    );
    if (!employee) {
      errors.push(`Line ${lineNumber}: no employee matches "${token}".`);
      return;
    }
    if (seen.has(employee.id)) {
      errors.push(`Line ${lineNumber}: ${employee.name} appears more than once.`);
      return;
    }
    seen.add(employee.id);
    entries.push({ employeeId: employee.id, days: String(Number(days)) });
  });
  return { entries, errors };
}

export function LopInputs({
  entries,
  onChange,
}: {
  entries: LopEntry[];
  onChange: (entries: LopEntry[]) => void;
}) {
  const [employeeId, setEmployeeId] = useState("");
  const [days, setDays] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [importOpen, setImportOpen] = useState(false);
  const [importText, setImportText] = useState("");
  const [importErrors, setImportErrors] = useState<string[]>([]);
  const fileRef = useRef<HTMLInputElement | null>(null);

  const { data, isLoading, isError: optionsError, refetch: refetchOptions } = useEmployeeOptions();
  const options = useMemo(() => data ?? EMPTY_OPTIONS, [data]);

  const usedIds = useMemo(() => new Set(entries.map((e) => e.employeeId)), [entries]);

  const add = () => {
    const value = Number(days);
    if (!employeeId) {
      setError("Pick an employee first.");
      return;
    }
    if (!days.trim() || Number.isNaN(value) || value < 0 || value > MAX_LOP_DAYS) {
      setError(`LOP days must be a number between 0 and ${MAX_LOP_DAYS} (fractions like 0.5 are allowed).`);
      return;
    }
    if (usedIds.has(employeeId)) {
      setError("That employee already has an LOP entry — edit or remove it first.");
      return;
    }
    setError(null);
    onChange([...entries, { employeeId, days: String(value) }]);
    setEmployeeId("");
    setDays("");
  };

  const updateDays = (id: string, value: string) => {
    onChange(entries.map((entry) => (entry.employeeId === id ? { ...entry, days: value } : entry)));
  };

  const applyImport = (text: string) => {
    const result = parseLopImport(text, options);
    setImportErrors(result.errors);
    if (result.entries.length === 0) return;
    const byId = new Map(entries.map((entry) => [entry.employeeId, entry]));
    for (const imported of result.entries) byId.set(imported.employeeId, imported);
    onChange([...byId.values()]);
    setImportText("");
  };

  const readFile = async (file: File | undefined) => {
    if (!file) return;
    const text = await file.text();
    setImportText(text);
    applyImport(text);
  };

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Label>Manual LOP days (optional)</Label>
        <div className="flex items-center gap-1.5">
          {entries.length > 0 && (
            <Button type="button" variant="ghost" size="sm" className="h-7" onClick={() => onChange([])}>
              Clear all
            </Button>
          )}
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="h-7"
            onClick={() => setImportOpen((value) => !value)}
          >
            <Upload className="mr-1 h-3.5 w-3.5" /> Bulk import
          </Button>
        </div>
      </div>
      <p className="text-xs text-muted-foreground">
        Per-employee loss-of-pay days override the attendance feed for this run.
        Leave empty to use attendance only. Edit a row&apos;s days inline, or import
        a list of <code>employeeCode, days</code> lines.
      </p>

      {importOpen && (
        <div className="space-y-1.5 rounded-lg border p-2.5">
          <Textarea
            aria-label="Bulk LOP import"
            rows={3}
            placeholder={"EMP001, 2\nEMP002, 0.5"}
            value={importText}
            onChange={(event) => setImportText(event.target.value)}
            className="font-mono text-xs"
          />
          <div className="flex flex-wrap items-center gap-2">
            <Button type="button" size="sm" onClick={() => applyImport(importText)} disabled={!importText.trim()}>
              Apply import
            </Button>
            <Button type="button" variant="outline" size="sm" onClick={() => fileRef.current?.click()}>
              Choose file…
            </Button>
            <input
              ref={fileRef}
              type="file"
              accept=".csv,.txt,text/csv,text/plain"
              className="hidden"
              aria-label="LOP import file"
              onChange={(event) => {
                void readFile(event.target.files?.[0]);
                event.target.value = "";
              }}
            />
            <span className="text-xs text-muted-foreground">CSV or TXT, one employee per line.</span>
          </div>
          {importErrors.length > 0 && (
            <ul role="alert" className="space-y-0.5 text-xs text-danger dark:text-danger">
              {importErrors.map((message) => <li key={message}>{message}</li>)}
            </ul>
          )}
        </div>
      )}

      {entries.length > 0 && (
        <ul className="space-y-1">
          {entries.map((entry) => {
            const emp = options.find((o) => o.id === entry.employeeId);
            const invalid = !isValidDays(entry.days);
            return (
              <li
                key={entry.employeeId}
                className="flex items-center gap-2 rounded-md border px-2.5 py-1.5 text-sm"
              >
                <span className="min-w-0 flex-1 truncate">
                  {emp ? `${emp.name} (${emp.employeeCode})` : entry.employeeId}
                </span>
                <Input
                  aria-label={`LOP days for ${emp ? emp.name : entry.employeeId}`}
                  aria-invalid={invalid || undefined}
                  type="number"
                  min="0"
                  max={MAX_LOP_DAYS}
                  step="0.5"
                  value={entry.days}
                  onChange={(event) => updateDays(entry.employeeId, event.target.value)}
                  className="h-7 w-20 text-right tabular-nums"
                />
                <span className="text-xs text-muted-foreground">day(s)</span>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="h-6 w-6 p-0"
                  aria-label="Remove LOP entry"
                  onClick={() => onChange(entries.filter((e) => e.employeeId !== entry.employeeId))}
                >
                  <X className="h-3.5 w-3.5" />
                </Button>
              </li>
            );
          })}
        </ul>
      )}

      <div className="flex items-end gap-2">
        <div className="min-w-0 flex-1 space-y-1.5">
          <Label id="payroll-lop-employee-label">Employee</Label>
          <Select value={employeeId} onValueChange={setEmployeeId} disabled={optionsError}>
            <SelectTrigger
              id="payroll-lop-employee"
              aria-labelledby="payroll-lop-employee-label"
              className="w-full"
            >
              <SelectValue placeholder={optionsError ? "Employees unavailable" : isLoading ? "Loading…" : "Select employee"} />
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
        <div className="w-24 space-y-1.5">
          <Label id="payroll-lop-days-label">Days</Label>
          <Input
            id="payroll-lop-days"
            aria-labelledby="payroll-lop-days-label"
            type="number"
            min="0"
            max={MAX_LOP_DAYS}
            step="0.5"
            value={days}
            onChange={(e) => setDays(e.target.value)}
            placeholder="0.5"
          />
        </div>
        <Button type="button" variant="outline" size="sm" onClick={add}>
          <Plus className="mr-1 h-3.5 w-3.5" /> Add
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
      {error && <p className="text-xs text-danger dark:text-danger">{error}</p>}
    </div>
  );
}

/** Builds the backend payload: employeeId -> days (validated numbers). Empty map = omit. */
export function toLopMap(entries: LopEntry[]): Record<string, number> | undefined {
  const map: Record<string, number> = {};
  for (const entry of entries) {
    const value = Number(entry.days);
    if (entry.employeeId && entry.days.trim() !== "" && Number.isFinite(value) && value >= 0) {
      map[entry.employeeId] = value;
    }
  }
  return Object.keys(map).length > 0 ? map : undefined;
}
