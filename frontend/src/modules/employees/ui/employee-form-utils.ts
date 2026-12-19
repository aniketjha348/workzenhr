// Employee form — option constants and pure state helpers (seed/prefill,
// password generation, small validators). Split from
// EmployeeFormDialog.tsx (behavior-preserving).
import type { EmployeeDTO } from "@/modules/employees/types";
import type { FormState } from "./employee-form-types";

export const NONE = "none";

export const EMPLOYMENT_TYPES = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"] as const;
export const EMPLOYMENT_STATUSES = ["PROBATION", "ACTIVE", "NOTICE_PERIOD", "EXITED"] as const;
export const LOGIN_ROLES = ["EMPLOYEE", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER"] as const;

export const GENDERS: { value: string; label: string }[] = [
  { value: "MALE", label: "Male" },
  { value: "FEMALE", label: "Female" },
  { value: "OTHER", label: "Other" },
];

export function blankForm(): FormState {
  return {
    firstName: "", lastName: "", email: "", phone: "", dateOfBirth: "", gender: NONE,
    address: "", city: "", state: "", pincode: "", departmentId: NONE, designationId: NONE,
    managerId: NONE, employmentType: "FULL_TIME", employmentStatus: "ACTIVE", joiningDate: "",
    workLocation: "", salaryMonthly: "", bankName: "", bankAccountNumber: "", ifscCode: "", bankAccountLast4: "",
    pan: "",
    uan: "", esiNumber: "", pfNumber: "", epsEligible: true, pfExempt: false,
    emergencyContactName: "", emergencyContactPhone: "", createLogin: false, loginPassword: "",
    loginRole: "EMPLOYEE",
  };
}

export function prefill(employee: EmployeeDTO): FormState {
  // Full account + IFSC ride on the DTO only for salary-permitted callers
  // (types.ts is outside this task's owned files — read via intersection).
  const bank = employee as EmployeeDTO & { bankAccountNumber?: string | null; ifscCode?: string | null };
  return {
    ...blankForm(),
    firstName: employee.firstName,
    lastName: employee.lastName,
    email: employee.email ?? "",
    phone: employee.phone ?? "",
    dateOfBirth: employee.dateOfBirth ?? "",
    gender: employee.gender ?? NONE,
    departmentId: employee.departmentId ?? NONE,
    designationId: employee.designationId ?? NONE,
    managerId: employee.managerId ?? NONE,
    employmentType: employee.employmentType,
    employmentStatus: employee.employmentStatus,
    joiningDate: employee.joiningDate,
    workLocation: employee.workLocation ?? "",
    address: employee.address ?? "",
    city: employee.city ?? "",
    state: employee.state ?? "",
    pincode: employee.pincode ?? "",
    // Keep the salary/bank/statutory section round-trippable on edit: the DTO
    // carries these only for salary-permitted callers, and submitting empty
    // strings as nulls would silently wipe stored data.
    salaryMonthly: employee.salaryMonthly != null ? String(employee.salaryMonthly) : "",
    bankName: employee.bankName ?? "",
    bankAccountNumber: bank.bankAccountNumber ?? "",
    ifscCode: bank.ifscCode ?? "",
    bankAccountLast4: employee.bankAccountLast4 ?? "",
    pan: employee.pan ?? "",
    emergencyContactName: employee.emergencyContactName ?? "",
    emergencyContactPhone: employee.emergencyContactPhone ?? "",
    uan: employee.uan ?? "",
    esiNumber: employee.esiNumber ?? "",
    pfNumber: employee.pfNumber ?? "",
    epsEligible: employee.epsEligible ?? true,
    pfExempt: employee.pfExempt ?? false,
  };
}

export function generatePassword(): string {
  // Mirror of the server-side generator (lib/auth.ts): 15 chars from a
  // 32-symbol unambiguous alphabet (~75 bits), grouped for transcription.
  // Uses WebCrypto — never Math.random — for a credential.
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const pick = () => {
    const buf = new Uint8Array(1);
    crypto.getRandomValues(buf);
    return alphabet[buf[0] % alphabet.length];
  };
  let pw = "";
  do {
    pw = Array.from({ length: 15 }, pick).join("");
  } while (!/\d/.test(pw)); // guarantee at least one digit
  return `${pw.slice(0, 5)}-${pw.slice(5, 10)}-${pw.slice(10)}`;
}

export const isStrong = (pw: string) => pw.length >= 8 && /[a-zA-Z]/.test(pw) && /\d/.test(pw);
export const orNull = (v: string) => (v.trim() === "" ? null : v.trim());
