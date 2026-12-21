"use client";

// Organization profile fields (incl. timezone) — extracted verbatim from
// `OrganizationTab` in `SettingsPage.tsx`; form state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { Building2 } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { COMPANY_SIZE_OPTIONS, INDUSTRY_OPTIONS, TIMEZONE_OPTIONS } from "./organization-constants";
import type { OrganizationForm } from "./settings-types";

export function OrganizationProfileSection({
  form,
  setForm,
}: {
  form: OrganizationForm;
  setForm: Dispatch<SetStateAction<OrganizationForm>>;
}) {
  return (
    <>
      <div className="flex items-center gap-2">
        <Building2 className="h-4 w-4 text-primary-strong" aria-hidden="true" />
        <p className="text-sm font-semibold">Organization profile</p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="org-settings-name">Organization name</Label>
          <Input id="org-settings-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} aria-describedby="org-settings-name-hint" />
          <p id="org-settings-name-hint" className="text-xs text-muted-foreground">Organization name needs at least 2 characters.</p>
        </div>
        <div className="space-y-1.5">
          <Label id="org-settings-industry-label">Industry</Label>
          <Select value={form.industry || "none"} onValueChange={(v) => setForm((f) => ({ ...f, industry: v === "none" ? "" : v }))}>
            <SelectTrigger id="org-settings-industry" aria-labelledby="org-settings-industry-label" className="w-full"><SelectValue placeholder="Select industry" /></SelectTrigger>
            <SelectContent>
              <SelectItem value="none">Not set</SelectItem>
              {INDUSTRY_OPTIONS.map((i) => (
                <SelectItem key={i} value={i}>{i}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="org-settings-company-size" id="org-settings-company-size-label">Company size</Label>
          <Select value={form.companySize || "none"} onValueChange={(v) => setForm((f) => ({ ...f, companySize: v === "none" ? "" : v }))}>
            <SelectTrigger id="org-settings-company-size" aria-labelledby="org-settings-company-size-label" className="w-full"><SelectValue placeholder="Select size" /></SelectTrigger>
            <SelectContent>
              <SelectItem value="none">Not set</SelectItem>
              {COMPANY_SIZE_OPTIONS.map((s) => (
                <SelectItem key={s} value={s}>{s} employees</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="org-settings-timezone" id="org-settings-timezone-label">Timezone</Label>
          <Select value={form.timezone} onValueChange={(v) => setForm((f) => ({ ...f, timezone: v }))}>
            <SelectTrigger id="org-settings-timezone" aria-labelledby="org-settings-timezone-label" aria-describedby="org-settings-timezone-hint" className="w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              {(TIMEZONE_OPTIONS.includes(form.timezone) ? TIMEZONE_OPTIONS : [form.timezone, ...TIMEZONE_OPTIONS]).map((tz) => (
                <SelectItem key={tz} value={tz}>{tz}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p id="org-settings-timezone-hint" className="text-xs text-muted-foreground">
            Business dates (attendance day, leave years, payroll cut-off) use this zone. Timestamps are stored in UTC.
          </p>
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="org-settings-about">About</Label>
          <Textarea id="org-settings-about"
            value={form.about}
            onChange={(e) => setForm((f) => ({ ...f, about: e.target.value }))}
            rows={3}
            placeholder="A short description of the organization…"
          />
        </div>
      </div>
    </>
  );
}
