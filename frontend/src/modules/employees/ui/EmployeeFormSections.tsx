"use client";

// Employee form — Personal and Job field sections (plus the shared
// Section wrapper). Split from EmployeeFormDialog.tsx (behavior-preserving).
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Field } from "@/components/shared/Field";
import { EMPLOYMENT_STATUSES, EMPLOYMENT_TYPES, GENDERS, NONE } from "./employee-form-utils";
import type { FormFieldSetter, FormState } from "./employee-form-types";
import type { DepartmentDTO, DesignationDTO, EmployeeOptionDTO } from "@/modules/employees/types";

export function Section({ title, description, children }: { title: string; description?: string; children: React.ReactNode }) {
  return (
    <section className="space-y-3">
      <div>
        <p className="text-sm font-semibold">{title}</p>
        {description && <p className="text-xs text-muted-foreground">{description}</p>}
      </div>
      {children}
    </section>
  );
}

export function PersonalSection({ form, set, errors }: { form: FormState; set: FormFieldSetter; errors?: Record<string, string> }) {
  return (
    <Section title="Personal">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="First name" required error={errors?.firstName} controlId="emp-first-name">
          <Input id="emp-first-name" aria-required value={form.firstName} onChange={(e) => set("firstName", e.target.value)} placeholder="Ananya" />
        </Field>
        <Field label="Last name" required error={errors?.lastName} controlId="emp-last-name">
          <Input id="emp-last-name" aria-required value={form.lastName} onChange={(e) => set("lastName", e.target.value)} placeholder="Rao" />
        </Field>
        <Field label="Email" error={errors?.email} controlId="emp-email">
          <Input id="emp-email" type="email" spellCheck={false} autoComplete="email" value={form.email} onChange={(e) => set("email", e.target.value)} placeholder="name@company.com" />
        </Field>
        <Field label="Phone" controlId="emp-phone">
          <Input id="emp-phone" type="tel" autoComplete="tel" inputMode="tel" value={form.phone} onChange={(e) => set("phone", e.target.value)} placeholder="+91 98765 43210" />
        </Field>
        <Field label="Date of birth" controlId="emp-date-of-birth">
          <Input id="emp-date-of-birth" type="date" value={form.dateOfBirth} onChange={(e) => set("dateOfBirth", e.target.value)} />
        </Field>
        <Field label="Gender" labelMode="labelledBy" labelId="emp-gender-label">
          {(ids) => (
            <Select value={form.gender} onValueChange={(v) => set("gender", v)}>
              <SelectTrigger id="emp-gender" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Unspecified</SelectItem>
                {GENDERS.map((g) => (
                  <SelectItem key={g.value} value={g.value}>{g.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Address" className="sm:col-span-2" controlId="emp-address">
          <Input id="emp-address" value={form.address} onChange={(e) => set("address", e.target.value)} placeholder="Street / locality" />
        </Field>
        <Field label="City" controlId="emp-city">
          <Input id="emp-city" value={form.city} onChange={(e) => set("city", e.target.value)} />
        </Field>
        <Field label="State" controlId="emp-state">
          <Input id="emp-state" value={form.state} onChange={(e) => set("state", e.target.value)} />
        </Field>
        <Field label="Pincode" controlId="emp-pincode">
          <Input id="emp-pincode" value={form.pincode} onChange={(e) => set("pincode", e.target.value)} />
        </Field>
      </div>
    </Section>
  );
}

export function JobSection({
  form, set, org, managers, orgError, managersError, refetchOrg, refetchManagers, errors,
}: {
  form: FormState;
  set: FormFieldSetter;
  org: { departments: DepartmentDTO[]; designations: DesignationDTO[] } | undefined;
  managers: EmployeeOptionDTO[];
  orgError: boolean;
  managersError: boolean;
  refetchOrg: () => void;
  refetchManagers: () => void;
  errors?: Record<string, string>;
}) {
  return (
    <Section title="Job">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Department" labelMode="labelledBy" labelId="emp-department-label">
          {(ids) => (
            <Select value={form.departmentId} onValueChange={(v) => set("departmentId", v)}>
              <SelectTrigger id="emp-department" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select department" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Unassigned</SelectItem>
                {(org?.departments ?? []).map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Designation" labelMode="labelledBy" labelId="emp-designation-label">
          {(ids) => (
            <Select value={form.designationId} onValueChange={(v) => set("designationId", v)}>
              <SelectTrigger id="emp-designation" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select designation" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Unassigned</SelectItem>
                {(org?.designations ?? []).map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.title}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Reporting manager" labelMode="labelledBy" labelId="emp-manager-label">
          {(ids) => (
            <Select value={form.managerId} onValueChange={(v) => set("managerId", v)}>
              <SelectTrigger id="emp-manager" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select manager" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>No manager</SelectItem>
                {managers.map((m) => (
                  <SelectItem key={m.id} value={m.id}>
                    {m.name} · {m.employeeCode}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Employment type" labelMode="labelledBy" labelId="emp-employment-type-label">
          {(ids) => (
            <Select value={form.employmentType} onValueChange={(v) => set("employmentType", v)}>
              <SelectTrigger id="emp-employment-type" aria-labelledby={ids.labelId} className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {EMPLOYMENT_TYPES.map((t) => (
                  <SelectItem key={t} value={t}>{t.replace("_", " ").toLowerCase()}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Employment status" labelMode="labelledBy" labelId="emp-employment-status-label">
          {(ids) => (
            <Select value={form.employmentStatus} onValueChange={(v) => set("employmentStatus", v)}>
              <SelectTrigger id="emp-employment-status" aria-labelledby={ids.labelId} className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {EMPLOYMENT_STATUSES.map((s) => (
                  <SelectItem key={s} value={s}>{s.replace("_", " ").toLowerCase()}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Joining date" required error={errors?.joiningDate} controlId="emp-joining-date">
          <Input id="emp-joining-date" aria-required type="date" value={form.joiningDate} onChange={(e) => set("joiningDate", e.target.value)} />
        </Field>
        <Field label="Work location" controlId="emp-work-location">
          <Input id="emp-work-location" value={form.workLocation} onChange={(e) => set("workLocation", e.target.value)} placeholder="e.g. Andheri HQ" />
        </Field>
      </div>
      {(orgError || managersError) && (
        <p className="text-xs text-destructive">
          Couldn&apos;t load {orgError ? "departments/designations" : "managers"}.{" "}
          <button
            type="button"
            className="underline"
            onClick={() => (orgError ? refetchOrg() : refetchManagers())}
          >
            Try again
          </button>
        </p>
      )}
    </Section>
  );
}
