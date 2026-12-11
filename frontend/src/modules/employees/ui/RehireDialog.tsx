"use client";

// Employee detail — rehire an EXITED employee as a NEW record
// (POST /employees/{id}/rehire, V15). Fields mirror the backend
// RehireRequest DTO: joiningDate is required; department, designation,
// manager, location, employment type, email and probation months are
// optional overrides (empty keeps the exited record's value), and an
// optional new login can be created with a different email.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import { api } from "@/shared/middleware/client-api.client";
import { todayStr } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import { EMPLOYMENT_TYPES, LOGIN_ROLES, NONE, isStrong } from "./employee-form-utils";
import { isRealDateString } from "./EmployeeProfileSectionDialogs";
import type { OrgData } from "./organization/organization-types";
import type { EmployeeDTO, EmployeeOptionDTO } from "@/modules/employees/types";

export function RehireDialog({
  employee, open, onOpenChange,
}: {
  employee: EmployeeDTO;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const [joiningDate, setJoiningDate] = useState(todayStr());
  const [email, setEmail] = useState("");
  const [departmentId, setDepartmentId] = useState(NONE);
  const [designationId, setDesignationId] = useState(NONE);
  const [managerId, setManagerId] = useState(NONE);
  const [locationId, setLocationId] = useState(NONE);
  const [employmentType, setEmploymentType] = useState(NONE);
  const [probationMonths, setProbationMonths] = useState("");
  const [createLogin, setCreateLogin] = useState(false);
  const [loginPassword, setLoginPassword] = useState("");
  const [loginRole, setLoginRole] = useState("EMPLOYEE");
  const [syncKey, setSyncKey] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };
  const clearError = (key: string) =>
    setErrors((prev) => {
      if (!prev[key]) return prev;
      const next = { ...prev };
      delete next[key];
      return next;
    });

  const nextKey = `${open}-${employee.id}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setJoiningDate(todayStr());
      setEmail("");
      setDepartmentId(NONE);
      setDesignationId(NONE);
      setManagerId(NONE);
      setLocationId(NONE);
      setEmploymentType(NONE);
      setProbationMonths("");
      setCreateLogin(false);
      setLoginPassword("");
      setLoginRole("EMPLOYEE");
      setErrors({});
    }
  }

  const org = useQuery({
    queryKey: ["tenant", "organization"],
    queryFn: () => api.get<OrgData>("/api/v1/tenant/organization"),
    enabled: open,
  });
  const managers = useQuery({
    queryKey: ["tenant", "employees", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    enabled: open,
  });
  const managerOptions = (managers.data?.rows ?? []).filter((m) => m.id !== employee.id);

  const mutation = useMutation({
    mutationFn: async (payload: Record<string, unknown>) => {
      const res = await api.post<unknown>(`/api/v1/tenant/employees/${employee.id}/rehire`, payload);
      const envelope = res as { employee?: EmployeeDTO; data?: { employee?: EmployeeDTO } };
      return envelope.employee ?? envelope.data?.employee ?? null;
    },
    onSuccess: (created) => {
      toast.success(created ? `Rehired as ${created.employeeCode}` : "Employee rehired");
      void qc.invalidateQueries({ queryKey: ["tenant", "employees"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "employee"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "organization"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "org-chart"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "overview"] });
      onOpenChange(false);
      if (created?.id) navigate(`/app/employees/${created.id}`);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function submit() {
    if (!joiningDate) return fail("joiningDate", "Joining date is required.", "rehire-joining-date");
    if (!isRealDateString(joiningDate)) return fail("joiningDate", "Joining date must be a real calendar date (YYYY-MM-DD).", "rehire-joining-date");
    const trimmedEmail = email.trim();
    if (trimmedEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      return fail("email", "Enter a valid email address.", "rehire-email");
    }
    let probation: number | undefined;
    if (probationMonths.trim() !== "") {
      probation = Number(probationMonths);
      if (!Number.isInteger(probation) || probation < 1 || probation > 24) {
        return fail("probationMonths", "Probation must be a whole number between 1 and 24 months.", "rehire-probation");
      }
    }
    if (createLogin) {
      if (!trimmedEmail || trimmedEmail.toLowerCase() === (employee.email ?? "").toLowerCase()) {
        return fail("email", "Creating a login needs a different email from the exited record.", "rehire-email");
      }
      if (!isStrong(loginPassword)) {
        return fail("loginPassword", "Login password must be at least 8 characters and contain letters and numbers.", "rehire-login-password");
      }
    }
    mutation.mutate({
      joiningDate,
      email: trimmedEmail || undefined,
      departmentId: departmentId === NONE ? undefined : departmentId,
      designationId: designationId === NONE ? undefined : designationId,
      managerId: managerId === NONE ? undefined : managerId,
      locationId: locationId === NONE ? undefined : locationId,
      employmentType: employmentType === NONE ? undefined : employmentType,
      probationMonths: probation,
      ...(createLogin ? { createLogin: true, loginPassword, loginRole } : {}),
    });
  }

  const name = employee.name ?? `${employee.firstName} ${employee.lastName}`;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={`Rehire ${name}`}
      description="Creates a new employment record (new employee code) linked to this exited record. Identity details are copied; any overrides below apply to the new record only."
      submitLabel="Rehire employee"
      maxWidth="2xl"
      className="max-h-[85vh] overflow-y-auto rounded-lg"
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Joining date" required error={errors.joiningDate} controlId="rehire-joining-date">
          <Input id="rehire-joining-date" aria-required type="date" value={joiningDate} onChange={(e) => { setJoiningDate(e.target.value); clearError("joiningDate"); }} />
        </Field>
        <Field label="Email" hint={employee.email ? `Leave empty to keep ${employee.email}` : undefined} error={errors.email} controlId="rehire-email">
          <Input id="rehire-email" type="email" spellCheck={false} autoComplete="email" value={email} onChange={(e) => { setEmail(e.target.value); clearError("email"); }} placeholder="New email address" />
        </Field>
        <Field label="Department" labelMode="labelledBy" labelId="rehire-department-label">
          {(ids) => (
            <Select value={departmentId} onValueChange={setDepartmentId}>
              <SelectTrigger id="rehire-department" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Keep current" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Keep current{employee.departmentName ? ` (${employee.departmentName})` : ""}</SelectItem>
                {(org.data?.departments ?? []).map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Designation" labelMode="labelledBy" labelId="rehire-designation-label">
          {(ids) => (
            <Select value={designationId} onValueChange={setDesignationId}>
              <SelectTrigger id="rehire-designation" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Keep current" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Keep current{employee.designationTitle ? ` (${employee.designationTitle})` : ""}</SelectItem>
                {(org.data?.designations ?? []).map((d) => (
                  <SelectItem key={d.id} value={d.id}>{d.title}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Reporting manager" labelMode="labelledBy" labelId="rehire-manager-label">
          {(ids) => (
            <Select value={managerId} onValueChange={setManagerId}>
              <SelectTrigger id="rehire-manager" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Keep current" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Keep current{employee.managerName ? ` (${employee.managerName})` : ""}</SelectItem>
                {managerOptions.map((m) => (
                  <SelectItem key={m.id} value={m.id}>{m.name} · {m.employeeCode}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Office location" labelMode="labelledBy" labelId="rehire-location-label">
          {(ids) => (
            <Select value={locationId} onValueChange={setLocationId}>
              <SelectTrigger id="rehire-location" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Keep current" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Keep current</SelectItem>
                {(org.data?.locations ?? []).map((l) => (
                  <SelectItem key={l.id} value={l.id}>{l.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Employment type" labelMode="labelledBy" labelId="rehire-type-label">
          {(ids) => (
            <Select value={employmentType} onValueChange={setEmploymentType}>
              <SelectTrigger id="rehire-type" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Keep current" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Keep current ({employee.employmentType.replace("_", " ").toLowerCase()})</SelectItem>
                {EMPLOYMENT_TYPES.map((t) => (
                  <SelectItem key={t} value={t}>{t.replace("_", " ").toLowerCase()}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Field label="Probation (months)" hint="1–24; leave empty to reset" error={errors.probationMonths} controlId="rehire-probation">
          <Input id="rehire-probation" type="number" min={1} max={24} step={1} inputMode="numeric" value={probationMonths} onChange={(e) => { setProbationMonths(e.target.value); clearError("probationMonths"); }} placeholder={employee.probationMonths != null ? String(employee.probationMonths) : "e.g. 3"} />
        </Field>
      </div>

      {(org.isError || managers.isError) && (
        <p role="alert" className="text-xs text-destructive">
          Couldn&apos;t load {org.isError ? "departments/designations/locations" : "managers"}.{" "}
          <button
            type="button"
            className="underline"
            onClick={() => (org.isError ? void org.refetch() : void managers.refetch())}
          >
            Try again
          </button>
        </p>
      )}

      <div className="mt-4 space-y-3">
        <div className="flex items-center justify-between rounded-lg border p-3">
          <div>
            <Label htmlFor="rehire-create-login" className="text-sm font-medium">Create a new login</Label>
            <p className="text-xs text-muted-foreground">The exited record&apos;s login stays linked to it, so the new login needs a different email.</p>
          </div>
          <Switch id="rehire-create-login" checked={createLogin} onCheckedChange={setCreateLogin} aria-label="Create a new login" />
        </div>
        {createLogin && (
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Login password" required error={errors.loginPassword} controlId="rehire-login-password">
              <Input id="rehire-login-password" aria-required type="password" autoComplete="new-password" value={loginPassword} onChange={(e) => { setLoginPassword(e.target.value); clearError("loginPassword"); }} />
            </Field>
            <Field label="Login role" labelMode="labelledBy" labelId="rehire-login-role-label">
              {(ids) => (
                <Select value={loginRole} onValueChange={setLoginRole}>
                  <SelectTrigger id="rehire-login-role" aria-labelledby={ids.labelId} className="w-full"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    {LOGIN_ROLES.map((r) => (
                      <SelectItem key={r} value={r}>{r.replace("_", " ").toLowerCase()}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </Field>
          </div>
        )}
      </div>
    </FormDialog>
  );
}
