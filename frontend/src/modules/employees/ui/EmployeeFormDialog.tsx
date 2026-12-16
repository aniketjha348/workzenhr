"use client";

// Create / edit employee dialog — shared by the employees directory and the
// employee detail page. Sections: Personal, Job, Salary & bank (perm-gated)
// and an optional login account (create mode only).
import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { FormDialog } from "@/components/shared/FormDialog";
import { useSeededState } from "@/components/shared/use-seeded-state";
import { api } from "@/shared/middleware/client-api.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { JobSection, PersonalSection } from "./EmployeeFormSections";
import { LoginSection, SalaryBankSection } from "./EmployeeFormSalaryLoginSections";
import { NONE, blankForm, isStrong, orNull, prefill } from "./employee-form-utils";
import type { FormState } from "./employee-form-types";
import type { DepartmentDTO, DesignationDTO, EmployeeDTO, EmployeeOptionDTO } from "@/modules/employees/types";

export function EmployeeFormDialog({
  open,
  onOpenChange,
  employee,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** When provided the dialog edits instead of creating. */
  employee?: EmployeeDTO | null;
  onSaved?: (employee: EmployeeDTO) => void;
}) {
  const permissions = usePermissions();
  const canReadSalary = hasPerm(permissions, "employees:read_salary");
  const qc = useQueryClient();
  // This component is always mounted (the FormDialog below owns open state),
  // so form state is seeded/reset via useSeededState: the seed key changes on
  // every open/close transition and whenever the edited employee changes,
  // which reproduces the old unmount-on-close fresh-state behaviour.
  const [form, setForm] = useSeededState(`${open}-${employee?.id ?? "new"}`, () =>
    employee ? prefill(employee) : blankForm()
  );
  const editing = Boolean(employee);

  const [errors, setErrors] = useState<Record<string, string>>({});
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => {
    setTouched(true);
    setForm((f) => ({ ...f, [key]: value }));
    setErrors((prev) => {
      if (!prev[key as string]) return prev;
      const next = { ...prev };
      delete next[key as string];
      return next;
    });
  };

  // Dirty tracking for the discard guard: any field edit marks the form
  // touched; the seed key changing (open/close, different employee) resets it
  // during render — the same pattern useSeededState uses.
  const seedKey = `${open}-${employee?.id ?? "new"}`;
  const [prevSeedKey, setPrevSeedKey] = useState(seedKey);
  const [touched, setTouched] = useState(false);
  if (seedKey !== prevSeedKey) {
    setPrevSeedKey(seedKey);
    if (touched) setTouched(false);
    setErrors({});
  }

  // Org + manager option lists (cached across pages via shared query keys).
  const { data: org, isError: orgError, refetch: refetchOrg } = useQuery({
    queryKey: ["tenant", "organization"],
    queryFn: () => api.get<{ departments: DepartmentDTO[]; designations: DesignationDTO[] }>("/api/v1/tenant/organization"),
    enabled: open,
  });
  const { data: managerOptions, isError: managersError, refetch: refetchManagers } = useEmployeeOptions({ status: "ACTIVE", enabled: open });
  const managers = useMemo(
    () => (managerOptions ?? []).filter((m) => m.id !== employee?.id),
    [managerOptions, employee?.id]
  );

  const mutation = useMutation({
    mutationFn: async () => {
      const base = {
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim(),
        email: orNull(form.email),
        phone: orNull(form.phone),
        dateOfBirth: orNull(form.dateOfBirth),
        gender: form.gender === NONE ? null : form.gender,
        address: orNull(form.address),
        city: orNull(form.city),
        state: orNull(form.state),
        pincode: orNull(form.pincode),
        departmentId: form.departmentId === NONE ? null : orNull(form.departmentId),
        designationId: form.designationId === NONE ? null : orNull(form.designationId),
        managerId: form.managerId === NONE ? null : orNull(form.managerId),
        employmentType: form.employmentType,
        employmentStatus: form.employmentStatus,
        joiningDate: form.joiningDate,
        workLocation: orNull(form.workLocation),
      };
      if (canReadSalary) {
        Object.assign(base, {
          salaryMonthly: form.salaryMonthly.trim() === "" ? null : Number(form.salaryMonthly),
          bankName: orNull(form.bankName),
          bankAccountNumber: orNull(form.bankAccountNumber),
          ifscCode: orNull(form.ifscCode),
          bankAccountLast4: orNull(form.bankAccountLast4),
          ...(form.pan.trim() ? { pan: form.pan.trim().toUpperCase() } : {}),
          uan: orNull(form.uan),
          esiNumber: orNull(form.esiNumber),
          pfNumber: orNull(form.pfNumber),
          epsEligible: form.epsEligible,
          pfExempt: form.pfExempt,
          emergencyContactName: orNull(form.emergencyContactName),
          emergencyContactPhone: orNull(form.emergencyContactPhone),
        });
      }
      if (editing) {
        const res = await api.patch<{ employee: EmployeeDTO }>(`/api/v1/tenant/employees/${employee!.id}`, base);
        return res.employee;
      }
      const payload: Record<string, unknown> = { ...base };
      if (form.createLogin && form.email.trim()) {
        payload.createLogin = true;
        payload.loginPassword = form.loginPassword;
        payload.loginRole = form.loginRole;
      }
      const res = await api.post<{ employee: EmployeeDTO }>("/api/v1/tenant/employees", payload);
      return res.employee;
    },
    onSuccess: (saved) => {
      toast.success(editing ? "Employee updated" : `Employee ${saved.employeeCode} created`);
      void qc.invalidateQueries({ queryKey: ["tenant", "employees"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "employee"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "organization"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "org-chart"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "overview"] });
      // Direct call on the caller's own handler — bypasses FormDialog's
      // submitting guard by design so a successful save can close.
      onOpenChange(false);
      onSaved?.(saved);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function submit() {
    if (!form.firstName.trim()) {
      fail("firstName", "First name is required.", "emp-first-name");
      return;
    }
    if (!form.lastName.trim()) {
      fail("lastName", "Last name is required.", "emp-last-name");
      return;
    }
    if (!form.joiningDate) {
      fail("joiningDate", "Joining date is required.", "emp-joining-date");
      return;
    }
    if (!editing && form.createLogin) {
      if (!form.email.trim()) {
        fail("email", "An email address is required to create a login.", "emp-email");
        return;
      }
      if (!isStrong(form.loginPassword)) {
        fail("loginPassword", "Login password must be at least 8 characters and contain letters and numbers.", "emp-login-password");
        return;
      }
    }
    mutation.mutate();
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      dirty={touched}
      onSubmit={submit}
      title={editing ? `Edit ${employee?.name ?? "employee"}` : "Add employee"}
      description={
        editing
          ? "Update personal, job and salary details. Changes are recorded in the employee timeline."
          : "A new employee code is assigned automatically. All fields except names and joining date are optional."
      }
      submitLabel={editing ? "Save changes" : "Create employee"}
      maxWidth="2xl"
      className="max-h-[85vh] overflow-y-auto rounded-lg"
    >
        <div className="space-y-6">
          <PersonalSection form={form} set={set} errors={errors} />
          <JobSection
            form={form}
            set={set}
            org={org}
            managers={managers}
            orgError={orgError}
            managersError={managersError}
            refetchOrg={refetchOrg}
            refetchManagers={refetchManagers}
            errors={errors}
          />
          {canReadSalary && (
            <SalaryBankSection form={form} set={set} />
          )}
          {!editing && (
            <LoginSection form={form} set={set} errors={errors} />
          )}
        </div>

    </FormDialog>
  );
}
