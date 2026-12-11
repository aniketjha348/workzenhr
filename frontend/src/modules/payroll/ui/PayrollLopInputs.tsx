"use client";

// Payroll — manual per-employee LOP (loss of pay) inputs (Wave AE).
// Shared by the new-run dialog and the run-detail recalculate flow.
// Values are sent as employeeLopDays { employeeId: days } — the manual map
// replaces the attendance feed per employee (backend rule, never adds).
import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

export interface LopEntry {
  employeeId: string;
  days: string;
}

const EMPTY_OPTIONS: EmployeeOptionDTO[] = [];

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

  const { data, isLoading, isError: optionsError, refetch: refetchOptions } = useQuery({
    queryKey: ["payroll", "lop-employee-options"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
  });
  const options = useMemo(() => data?.rows ?? EMPTY_OPTIONS, [data]);

  const usedIds = useMemo(() => new Set(entries.map((e) => e.employeeId)), [entries]);

  const add = () => {
    const value = Number(days);
    if (!employeeId) {
      setError("Pick an employee first.");
      return;
    }
    if (!days.trim() || Number.isNaN(value) || value < 0 || value > 31) {
      setError("LOP days must be a number between 0 and 31 (fractions like 0.5 are allowed).");
      return;
    }
    if (usedIds.has(employeeId)) {
      setError("That employee already has an LOP entry — remove it first.");
      return;
    }
    setError(null);
    onChange([...entries, { employeeId, days: String(value) }]);
    setEmployeeId("");
    setDays("");
  };

  return (
    <div className="space-y-2">
      <Label>Manual LOP days (optional)</Label>
      <p className="text-xs text-muted-foreground">
        Per-employee loss-of-pay days override the attendance feed for this run.
        Leave empty to use attendance only.
      </p>
      {entries.length > 0 && (
        <ul className="space-y-1">
          {entries.map((entry) => {
            const emp = options.find((o) => o.id === entry.employeeId);
            return (
              <li
                key={entry.employeeId}
                className="flex items-center justify-between rounded-md border px-2.5 py-1.5 text-sm"
              >
                <span>
                  {emp ? `${emp.name} (${emp.employeeCode})` : entry.employeeId}
                  <span className="ml-2 font-medium tabular-nums">{entry.days} day(s)</span>
                </span>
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
            max="31"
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
    if (entry.employeeId && !Number.isNaN(value) && value > 0) {
      map[entry.employeeId] = value;
    }
  }
  return Object.keys(map).length > 0 ? map : undefined;
}
