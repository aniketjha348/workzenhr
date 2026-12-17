"use client";

// Create / edit employee dialog — shared by the employees directory and the
// employee detail page. Sections: Personal, Job, Salary & bank (perm-gated)
// and an optional login account (create mode only).
import { useEffect, useMemo, useRef, useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { FormWizard, type FormWizardStep } from "@/components/shared/FormWizard";
import { useSeededState } from "@/components/shared/use-seeded-state";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useOrganization, useSaveEmployee } from "@/modules/employees/services/employee-queries";
import { JobSection, PersonalSection } from "./EmployeeFormSections";
import { LoginSection, SalaryBankSection } from "./EmployeeFormSalaryLoginSections";
import { NONE, blankForm, isStrong, orNull, prefill } from "./employee-form-utils";
import type { FormState } from "./employee-form-types";
import type { EmployeeDTO } from "@/modules/employees/types";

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
  // This component is always mounted (the FormDialog below owns open state),
  // so form state is seeded/reset via useSeededState: the seed key changes on
  // every open/close transition and whenever the edited employee changes,
  // which reproduces the old unmount-on-close fresh-state behaviour.
  const [form, setForm] = useSeededState(`${open}-${employee?.id ?? "new"}`, () =>
    employee ? prefill(employee) : blankForm()
  );
  const editing = Boolean(employee);

  const [errors, setErrors] = useState<Record<string, string>>({});
  // Wizard step (0 = Personal). Reset whenever the dialog reopens or the
  // edited employee changes, alongside the rest of the form seed.
  const [step, setStep] = useState(0);
  // Control to focus after a step switch renders (e.g. an invalid field on an
  // earlier step reached from the final Submit). A ref, not state: focusing
  // is a DOM side effect and must not trigger another render.
  const pendingFocusRef = useRef<string | null>(null);
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    const el = document.getElementById(controlId);
    if (el) {
      pendingFocusRef.current = null;
      el.focus();
    } else {
      pendingFocusRef.current = controlId;
    }
  };

  useEffect(() => {
    const id = pendingFocusRef.current;
    if (!id) return;
    pendingFocusRef.current = null;
    document.getElementById(id)?.focus();
  }, [step]);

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
    setStep(0);
  }

  // A deferred focus belongs to the record the dialog was showing — drop it
  // when the dialog reopens or switches employee (effect, not render).
  useEffect(() => {
    pendingFocusRef.current = null;
  }, [seedKey]);

  // Org + manager option lists (cached across pages via shared query keys).
  const { data: org, isError: orgError, refetch: refetchOrg } = useOrganization({ enabled: open });
  const { data: managerOptions, isError: managersError, refetch: refetchManagers } = useEmployeeOptions({ status: "ACTIVE", enabled: open });
  const managers = useMemo(
    () => (managerOptions ?? []).filter((m) => m.id !== employee?.id),
    [managerOptions, employee?.id]
  );

  function buildEmployeePayload(): Record<string, unknown> {
    const base: Record<string, unknown> = {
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
    if (!editing && form.createLogin && form.email.trim()) {
      base.createLogin = true;
      base.loginPassword = form.loginPassword;
      base.loginRole = form.loginRole;
    }
    return base;
  }

  const mutation = useSaveEmployee({
    onSuccess: (saved) => {
      // Direct call on the caller's own handler — bypasses FormDialog's
      // submitting guard by design so a successful save can close.
      onOpenChange(false);
      onSaved?.(saved);
    },
  });

  // Wizard steps: Personal -> Job -> Salary & access (salary only when the
  // role may read it; login only when creating). A role with no salary
  // permission and no login step edits in two steps instead of a dead third.
  const steps: FormWizardStep[] = [
    {
      id: "personal",
      title: "Personal",
      content: <PersonalSection form={form} set={set} errors={errors} />,
    },
    {
      id: "job",
      title: "Job",
      content: (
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
      ),
    },
  ];
  if (canReadSalary) {
    steps.push({
      id: "salary-access",
      title: editing ? "Salary & bank" : "Salary & access",
      content: (
        <div className="space-y-6">
          <SalaryBankSection form={form} set={set} />
          {!editing && <LoginSection form={form} set={set} errors={errors} />}
        </div>
      ),
    });
  } else if (!editing) {
    steps.push({
      id: "access",
      title: "Access",
      content: <LoginSection form={form} set={set} errors={errors} />,
    });
  }

  function validateStep(index: number): boolean {
    if (index === 0) {
      if (!form.firstName.trim()) {
        fail("firstName", "First name is required.", "emp-first-name");
        return false;
      }
      if (!form.lastName.trim()) {
        fail("lastName", "Last name is required.", "emp-last-name");
        return false;
      }
      return true;
    }
    if (index === 1) {
      if (!form.joiningDate) {
        fail("joiningDate", "Joining date is required.", "emp-joining-date");
        return false;
      }
      return true;
    }
    // Final step (create mode): an enabled login needs email + strong password.
    if (!editing && form.createLogin) {
      if (!form.email.trim()) {
        fail("email", "An email address is required to create a login.", "emp-email");
        return false;
      }
      if (!isStrong(form.loginPassword)) {
        fail("loginPassword", "Login password must be at least 8 characters and contain letters and numbers.", "emp-login-password");
        return false;
      }
    }
    return true;
  }

  // Required fields from an earlier step can be cleared after jumping back;
  // the last-step Submit re-checks them and returns to the offending step.
  function firstInvalidEarlierStep(): number | null {
    if (!form.firstName.trim() || !form.lastName.trim()) return 0;
    if (steps.length > 1 && !form.joiningDate) return 1;
    return null;
  }

  function submit() {
    if (!validateStep(step)) return;
    if (step < steps.length - 1) {
      setStep(step + 1);
      return;
    }
    const earlier = firstInvalidEarlierStep();
    if (earlier !== null) {
      validateStep(earlier);
      setStep(earlier);
      return;
    }
    mutation.mutate({ id: editing && employee ? employee.id : null, payload: buildEmployeePayload() });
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
      footer={null}
      className="max-h-[85vh] overflow-y-auto rounded-lg"
    >
      <FormWizard
        steps={steps}
        current={step}
        onStepChange={setStep}
        validateStep={validateStep}
      />
    </FormDialog>
  );
}
