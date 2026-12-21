"use client";

// Leave year policy — extracted verbatim from `OrganizationTab` in
// `SettingsPage.tsx`; form state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { CalendarDays } from "lucide-react";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import type { OrganizationForm } from "./settings-types";

export function LeaveYearSection({
  form,
  setForm,
}: {
  form: OrganizationForm;
  setForm: Dispatch<SetStateAction<OrganizationForm>>;
}) {
  return (
    <div className="space-y-3 border-t pt-4">
      <div className="flex items-center gap-2">
        <CalendarDays className="h-4 w-4 text-primary-strong" />
        <p className="text-sm font-semibold">Leave year</p>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label id="org-settings-leave-year-label">Leave year starts</Label>
          <Select
            value={form.leaveYearType}
            onValueChange={(v) => setForm((f) => ({ ...f, leaveYearType: v }))}
          >
            <SelectTrigger aria-labelledby="org-settings-leave-year-label" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="CALENDAR">Calendar year (Jan – Dec)</SelectItem>
              <SelectItem value="FINANCIAL">Financial year (Apr – Mar)</SelectItem>
              <SelectItem value="CUSTOM">Custom start month</SelectItem>
            </SelectContent>
          </Select>
        </div>
        {form.leaveYearType === "CUSTOM" && (
          <div className="space-y-1.5">
            <Label id="org-settings-leave-month-label">Start month</Label>
            <Select
              value={String(form.leaveYearStartMonth)}
              onValueChange={(v) => setForm((f) => ({ ...f, leaveYearStartMonth: Number(v) }))}
            >
              <SelectTrigger aria-labelledby="org-settings-leave-month-label" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {["January","February","March","April","May","June","July","August","September","October","November","December"].map((m, i) => (
                  <SelectItem key={m} value={String(i + 1)}>{m}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        )}
        <div className="flex items-center justify-between rounded-md border p-3 sm:col-span-2">
          <div>
            <p className="text-sm font-medium">Allow cross-year leave requests</p>
            <p className="text-xs text-muted-foreground">
              One request may span a leave-year boundary; each year&apos;s balance is validated and deducted separately.
            </p>
          </div>
          <Switch
            checked={form.allowCrossYearLeave}
            onCheckedChange={(allowCrossYearLeave) => setForm((f) => ({ ...f, allowCrossYearLeave }))}
            aria-label="Allow cross-year leave requests"
          />
        </div>
      </div>
      <p className="text-xs text-muted-foreground">
        Balances, carry-forward and cross-year splits follow this boundary (default: calendar year).
      </p>
    </div>
  );
}
