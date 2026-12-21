"use client";

// Tax declarations lock date — extracted verbatim from `OrganizationTab` in
// `SettingsPage.tsx`; form state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { CalendarDays } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { OrganizationForm } from "./settings-types";

export function TaxDeclarationsSection({
  form,
  setForm,
}: {
  form: OrganizationForm;
  setForm: Dispatch<SetStateAction<OrganizationForm>>;
}) {
  const taxLockInvalid =
    form.taxDeclarationLockDayMonth.trim() !== "" &&
    !/^(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/.test(form.taxDeclarationLockDayMonth.trim());
  return (
    <div className="space-y-3 border-t pt-4">
      <div className="flex items-center gap-2">
        <CalendarDays className="h-4 w-4 text-primary-strong" />
        <p className="text-sm font-semibold">Tax declarations</p>
      </div>
      <div className="space-y-1.5">
        <Label htmlFor="org-settings-tax-lock">Declaration lock date (MM-DD)</Label>
        <Input
          id="org-settings-tax-lock"
          className="w-40"
          value={form.taxDeclarationLockDayMonth}
          onChange={(e) => setForm((f) => ({ ...f, taxDeclarationLockDayMonth: e.target.value }))}
          placeholder="e.g. 01-31"
          maxLength={5}
          aria-invalid={taxLockInvalid || undefined}
          aria-describedby={taxLockInvalid ? "org-settings-tax-lock-hint org-settings-tax-lock-error" : "org-settings-tax-lock-hint"}
        />
        {taxLockInvalid && (
          <p id="org-settings-tax-lock-error" className="text-xs text-danger">
            Use MM-DD, e.g. 01-31.
          </p>
        )}
        <p id="org-settings-tax-lock-hint" className="text-xs text-muted-foreground">
          Month-day in the financial year&apos;s end year — e.g. 01-31 locks FY 2026-27 declarations on 31 Jan 2027.
          Employees can no longer edit or submit after that date. Leave blank for no lock.
        </p>
      </div>
    </div>
  );
}
