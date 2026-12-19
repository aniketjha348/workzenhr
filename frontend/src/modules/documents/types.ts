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

/** One row of a document's append-only access trail (GET /documents/{id}/access-logs). */
export interface DocumentAccessLogDTO {
  id: string;
  /** TenantUser id of the actor. */
  userId: string;
  /** DOWNLOAD today; VIEW reserved by the backend. */
  action: string;
  ip: string | null;
  createdAt: string;
  /** Actor email stamped at write time (V41); null on legacy rows. */
  actorEmail?: string | null;
  /** Version downloaded (V66); null for the document row or legacy rows. */
  documentVersionId?: string | null;
}

/** One immutable upload of a logical document (issue #116). */
export interface DocumentVersionDTO {
  id: string;
  documentId: string;
  versionNumber: number;
  name: string;
  sizeBytes: number | null;
  mimeType: string;
  uploadedBy: string;
  note: string | null;
  createdAt: string;
  /** The version the register currently points at. */
  current: boolean;
}

/** Category taxonomy entry (retention is informational until the retention job lands). */
export interface DocumentCategoryDTO {
  value: string;
  label: string;
  retentionMonths: number;
  requiresExpiry: boolean;
  description: string;
}

export type ExpiryBucket = "EXPIRED" | "DUE_7" | "DUE_30" | "DUE_60";

export interface DocumentExpiryRowDTO {
  document: DocumentDTO;
  daysUntilExpiry: number;
  bucket: ExpiryBucket;
}

export interface DocumentExpirySummaryDTO {
  expired: number;
  dueIn7Days: number;
  dueIn30Days: number;
  dueIn60Days: number;
  rows: DocumentExpiryRowDTO[];
}

export interface DocumentExpiryReminderResult {
  notified: number;
  skipped: number;
  skippedDocumentIds: string[];
}

export interface DocumentAccessTrailRowDTO {
  id: string;
  documentId: string;
  documentName: string | null;
  documentVersionId: string | null;
  userId: string;
  actorEmail: string | null;
  action: string;
  ip: string | null;
  createdAt: string;
}

export interface DocumentAccessTrailPageResponse {
  rows: DocumentAccessTrailRowDTO[];
  total: number;
  page: number;
  pageSize: number;
}

export interface DocumentSignatureSignerDTO {
  id: string;
  signerName: string;
  signerEmail: string;
  signerOrder: number;
  status: string; // PENDING | SIGNED | DECLINED
  signedAt: string | null;
}

export interface DocumentSignatureRequestDTO {
  id: string;
  subjectType: string; // DOCUMENT | LETTER_REQUEST | OFFER
  subjectId: string;
  documentId: string | null;
  letterRequestId: string | null;
  offerId: string | null;
  provider: string;
  envelopeId: string;
  status: string; // SENT | SIGNED | DECLINED | VOIDED
  subject: string;
  message: string | null;
  createdBy: string | null;
  sentAt: string | null;
  completedAt: string | null;
  signedDocumentId: string | null;
  createdAt: string;
  updatedAt: string;
  signers: DocumentSignatureSignerDTO[];
}

/** ESS vault (GET /documents/mine): what the employee owns or signed. */
export interface EmployeeDocumentVaultDTO {
  documents: DocumentDTO[];
  letters: LetterRequestDTO[];
  signatureRequests: DocumentSignatureRequestDTO[];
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
  /** E-sign envelope (issue #116), null until a letter is sent for signature. */
  signatureStatus?: string | null;
  signatureRequestId?: string | null;
  signatureEnvelopeId?: string | null;
}
