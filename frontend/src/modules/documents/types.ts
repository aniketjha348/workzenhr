// Documents module DTOs (split from `@/lib/types` per plan §6 — the
// `Document` and `Letters` sections move here verbatim; `@/lib/types` is not
// edited in this wave and its copies are deleted when the types split lands
// in W23).

export interface DocumentDTO {
  id: string;
  name: string;
  category: string;
  employeeId: string | null;
  employeeName?: string | null;
  sizeBytes: number;
  mimeType: string;
  visibility: string;
  expiresAt: string | null;
  uploadedBy: string;
  createdAt: string;
}

export interface LetterTemplateDTO {
  id: string;
  name: string;
  kind: string; // EXPERIENCE | RELIEVING | EMPLOYMENT_PROOF | ADDRESS_PROOF | SALARY_PROOF | CUSTOM
  body: string;
  requiresApproval: boolean;
  active: boolean;
}

export interface LetterRequestDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  templateId: string;
  templateName: string;
  kind: string;
  /** From the template: true → must be APPROVED before it can be issued. */
  requiresApproval?: boolean;
  status: string; // PENDING | APPROVED | REJECTED | ISSUED
  note: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  reviewNote: string | null;
  letterBody: string | null;
  serialNumber: string | null;
  issuedAt: string | null;
  createdAt: string;
}
