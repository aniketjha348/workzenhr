"use client";

// Biometric employee mapping dialog (Wave BF): pick a device, enter the code
// as enrolled on the device, choose the Workzen employee. CSV bulk import is
// a separate client-side parse (deviceEmployeeCode,employeeCode[,note]).

import { useMemo, useRef, useState } from "react";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import type { DeviceDto, EmployeeOption } from "./biometric-types";

export interface MappingForm {
  deviceId: string;
  deviceEmployeeCode: string;
  employeeId: string;
  note: string;
}

export interface CsvRow {
  deviceEmployeeCode: string;
  employeeCode: string;
  note: string | null;
}

/** Parse "deviceEmployeeCode,employeeCode[,note]" lines; header row skipped. */
export function parseMappingsCsv(text: string): { rows: CsvRow[]; problemLines: string[] } {
  const rows: CsvRow[] = [];
  const problemLines: string[] = [];
  const lines = text.split(/\r?\n/);
  lines.forEach((raw, idx) => {
    const line = raw.trim();
    if (!line) return;
    if (idx === 0 && /device/i.test(line)) return; // header
    const parts = line.split(",").map((p) => p.trim());
    const [deviceEmployeeCode = "", employeeCode = "", note] = parts;
    if (!deviceEmployeeCode || !employeeCode) {
      problemLines.push(`Line ${idx + 1}: needs at least deviceEmployeeCode,employeeCode`);
      return;
    }
    rows.push({ deviceEmployeeCode, employeeCode, note: note ? note : null });
  });
  return { rows, problemLines };
}

export function BiometricMappingDialog({
  open,
  onOpenChange,
  devices,
  employees,
  employeesUnavailable,
  loading,
  onSave,
  onImportCsv,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  devices: DeviceDto[];
  employees: EmployeeOption[];
  /** B2: employees query failed — the select would otherwise look merely empty. */
  employeesUnavailable?: boolean;
  loading: boolean;
  onSave: (form: MappingForm) => void;
  onImportCsv: (deviceId: string, rows: CsvRow[]) => void;
}) {
  const [form, setForm] = useState<MappingForm>({ deviceId: "", deviceEmployeeCode: "", employeeId: "", note: "" });
  const [csvText, setCsvText] = useState("");
  const fileRef = useRef<HTMLInputElement | null>(null);

  const parsed = useMemo(() => parseMappingsCsv(csvText), [csvText]);
  const valid = form.deviceId !== "" && form.deviceEmployeeCode.trim().length > 0 && form.employeeId !== "";
  const csvValid = form.deviceId !== "" && parsed.rows.length > 0;

  const onFile = async (file: File | undefined) => {
    if (!file) return;
    setCsvText(await file.text());
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Map device employee</DialogTitle>
          <DialogDescription>
            Connect the code enrolled on a biometric device to a Workzen employee.
            Re-mapping closes the previous mapping and keeps its history.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="bio-map-device">Device</Label>
            <Select value={form.deviceId || undefined} onValueChange={(v) => setForm({ ...form, deviceId: v })}>
              <SelectTrigger id="bio-map-device">
                <SelectValue placeholder="Select device" />
              </SelectTrigger>
              <SelectContent>
                {devices.map((d) => (
                  <SelectItem key={d.id} value={d.id}>
                    {d.label ?? d.serialNumber} ({d.vendor ?? "—"})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="bio-map-code">Device employee code</Label>
              <Input
                id="bio-map-code"
                value={form.deviceEmployeeCode}
                onChange={(e) => setForm({ ...form, deviceEmployeeCode: e.target.value })}
                placeholder="e.g. 7 or EMP001"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="bio-map-employee">Workzen employee</Label>
              <Select value={form.employeeId || undefined} onValueChange={(v) => setForm({ ...form, employeeId: v })}>
                <SelectTrigger id="bio-map-employee">
                  <SelectValue placeholder="Select employee" />
                </SelectTrigger>
                <SelectContent>
                  {employees.map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} ({e.code})
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {employeesUnavailable && (
                <p className="text-xs text-muted-foreground">Couldn't load employees.</p>
              )}
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="bio-map-note">Note (optional)</Label>
            <Input id="bio-map-note" value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} placeholder="e.g. Transferred to Gate B" />
          </div>

          <div className="space-y-2 border-t pt-3">
            <Label htmlFor="bio-map-csv">Bulk import (CSV)</Label>
            <p className="text-xs text-muted-foreground">
              Columns: <code>deviceEmployeeCode,employeeCode[,note]</code>. Paste below or choose a file.
            </p>
            <Textarea
              id="bio-map-csv"
              className="min-h-24"
              value={csvText}
              onChange={(e) => setCsvText(e.target.value)}
              placeholder={"7,EMP001\n12,EMP002"}
            />
            <input ref={fileRef} type="file" accept=".csv,text/csv" className="hidden" onChange={(e) => void onFile(e.target.files?.[0])} />
            <div className="flex items-center gap-2">
              <Button variant="outline" size="sm" type="button" onClick={() => fileRef.current?.click()}>
                Choose CSV file
              </Button>
              <span className="text-xs text-muted-foreground">{parsed.rows.length} valid row(s)</span>
            </div>
            {parsed.problemLines.length > 0 && (
              <ul className="list-disc pl-5 text-xs text-destructive">
                {parsed.problemLines.slice(0, 5).map((p) => (
                  <li key={p}>{p}</li>
                ))}
              </ul>
            )}
            <Button
              variant="secondary"
              size="sm"
              type="button"
              disabled={!csvValid || loading}
              onClick={() => onImportCsv(form.deviceId, parsed.rows)}
            >
              Import CSV rows
            </Button>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            Save mapping
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
