"use client";

// Payroll - TDS certificates import form. Split from TaxCertificatesTab.tsx
// (behavior-preserving): employee picker and TRACES PDF import fields.
import type { Dispatch, SetStateAction } from "react";
import { Upload } from "lucide-react";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { TaxCertificateDTO } from "@/modules/payroll/types";
import type { TaxCertificateNaming } from "@/modules/payroll/calculators/tax-certificate";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";

export function TaxCertificateImportForm({
  employeeSearchInput,
  setEmployeeSearchInput,
  employeeId,
  setEmployeeId,
  employeeOptions,
  optionsIsError,
  optionsError,
  refetchOptions,
  financialYear,
  setFinancialYear,
  file,
  setFile,
  supersedeCandidates,
  supersedesId,
  setSupersedesId,
  isDuplicate,
  setIsDuplicate,
  annexureByUs,
  setAnnexureByUs,
  busy,
  naming,
  onImport,
}: {
  employeeSearchInput: string;
  setEmployeeSearchInput: Dispatch<SetStateAction<string>>;
  employeeId: string;
  setEmployeeId: Dispatch<SetStateAction<string>>;
  employeeOptions: { rows: EmployeeOptionDTO[] } | undefined;
  optionsIsError: boolean;
  optionsError: Error | null;
  refetchOptions: () => Promise<unknown>;
  financialYear: string;
  setFinancialYear: Dispatch<SetStateAction<string>>;
  file: File | null;
  setFile: Dispatch<SetStateAction<File | null>>;
  supersedeCandidates: TaxCertificateDTO[];
  supersedesId: string;
  setSupersedesId: Dispatch<SetStateAction<string>>;
  isDuplicate: boolean;
  setIsDuplicate: Dispatch<SetStateAction<boolean>>;
  annexureByUs: boolean;
  setAnnexureByUs: Dispatch<SetStateAction<boolean>>;
  busy: boolean;
  naming: TaxCertificateNaming | undefined;
  onImport: () => void;
}) {
  return (
  <form
    className="flex flex-wrap items-end gap-2 rounded-lg border p-3"
    onSubmit={(e) => {
      e.preventDefault();
      onImport();
    }}
  >
    <label className="text-xs font-medium">
      Employee
      <Input
        className="mt-1 w-56"
        placeholder="Search employees…"
        aria-label="Search employees"
        value={employeeSearchInput}
        onChange={(e) => setEmployeeSearchInput(e.target.value)}
      />
      <Select value={employeeId} onValueChange={setEmployeeId}>
        <SelectTrigger className="mt-1 w-56" aria-label="Employee">
          <SelectValue placeholder="Select employee" />
        </SelectTrigger>
        <SelectContent>
          {(employeeOptions?.rows ?? []).map((o) => (
            <SelectItem key={o.id} value={o.id}>
              {o.name} ({o.employeeCode})
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </label>
    {optionsIsError && (
      <div className="basis-full">
        <InlineErrorMessage message={optionsError?.message ?? "Couldn't load employees."} error={optionsError} onRetry={() => void refetchOptions()} />
      </div>
    )}
    <label className="text-xs font-medium">
      Financial year
      <Input
        className="mt-1 w-28"
        placeholder="2026-27"
        value={financialYear}
        onChange={(e) => setFinancialYear(e.target.value.trim())}
      />
    </label>
    <label className="text-xs font-medium">
      Official certificate (PDF from TRACES)
      <Input
        className="mt-1 w-64"
        type="file"
        accept="application/pdf"
        onChange={(e) => setFile(e.target.files?.[0] ?? null)}
      />
    </label>
    {supersedeCandidates.length > 0 && (
      <label className="text-xs font-medium">
        Corrects (supersedes)
        <Select value={supersedesId} onValueChange={setSupersedesId}>
          <SelectTrigger className="mt-1 w-52" aria-label="Corrects (supersedes)">
            <SelectValue placeholder="New certificate (no)" />
          </SelectTrigger>
          <SelectContent>
            {supersedeCandidates.map((c) => (
              <SelectItem key={c.id} value={c.id}>
                {c.formLabel} · {c.status} · {c.fileName}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </label>
    )}
    <label className="flex items-center gap-1.5 text-xs font-medium">
      <input type="checkbox" checked={isDuplicate} onChange={(e) => setIsDuplicate(e.target.checked)} />
      Duplicate certificate
    </label>
    <label className="flex items-center gap-1.5 text-xs font-medium">
      <input type="checkbox" checked={annexureByUs} onChange={(e) => setAnnexureByUs(e.target.checked)} />
      Part C Annexure-I issued by us
    </label>
    <Button type="submit" disabled={busy || !employeeId || !naming || !file}>
      <Upload className="mr-1.5 h-3.5 w-3.5" /> Import
    </Button>
    {financialYear && !naming && (
      <span className="text-xs text-destructive">Enter financial year as YYYY-YY (consecutive years).</span>
    )}
    {naming && (
      <span className="text-xs text-muted-foreground">
        This year&apos;s certificate is {naming.formLabel} (against {naming.statementLabel}).
      </span>
    )}
  </form>
  );
}
