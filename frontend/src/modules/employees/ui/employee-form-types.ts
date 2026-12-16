// Employee form — shared form-state types.
// Split from EmployeeFormDialog.tsx (behavior-preserving); the pure state
// helpers and option constants live in employee-form-utils.ts.

export interface FormState {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  dateOfBirth: string;
  gender: string;
  address: string;
  city: string;
  state: string;
  pincode: string;
  departmentId: string;
  designationId: string;
  managerId: string;
  employmentType: string;
  employmentStatus: string;
  joiningDate: string;
  workLocation: string;
  salaryMonthly: string;
  bankName: string;
  bankAccountNumber: string;
  ifscCode: string;
  bankAccountLast4: string;
  pan: string;
  uan: string;
  esiNumber: string;
  pfNumber: string;
  epsEligible: boolean;
  pfExempt: boolean;
  emergencyContactName: string;
  emergencyContactPhone: string;
  createLogin: boolean;
  loginPassword: string;
  loginRole: string;
}

export type FormFieldSetter = <K extends keyof FormState>(key: K, value: FormState[K]) => void;
