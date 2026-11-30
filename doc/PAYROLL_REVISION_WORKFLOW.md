# WorkZen Payroll Revision and Review Workflow

This document describes Phase 1 and Phase 2 of the payroll integrity upgrade. It applies to tenant HRMS only. WorkZen remains a software provider: the company owns payroll decisions, payments and statutory filings. No internal approval is represented as government acceptance.

## Data model

Two tenant-owned models were added without rewriting the existing payroll engine:

- `PayrollRevision`: one immutable calculation snapshot per run version. Stores `snapshot`, `snapshotHash`, status, preparation/submission/approval/rejection/lock timestamps, and the actor email. Unique on `(tenantId, payrollRunId, version)`.
- `PayrollReview`: one reviewer decision record per invited reviewer per revision. Stores reviewer type, reviewer email, status, decision timestamp, mandatory rejection reason, optional comment and attachment reference.

`PayrollRunStatus` gained `IN_REVIEW`. Existing `DRAFT`, `APPROVED`, `PAID` and `CANCELLED` behavior is preserved.

## Snapshot contract

`src/lib/server/payroll-revisions.ts` builds a versioned JSON snapshot:

- `schemaVersion: 1`
- period and totals
- rule stamps
- per-employee rows with gross, earnings, deductions, net pay, parsed component arrays, tax breakup and structure id

`snapshotHash()` recursively canonicalizes object key order before SHA-256, so a nested payslip change always changes the hash. A revision is never edited in place. `createRevision()` refuses to create a new revision when the hash matches the latest revision (`NO_OP_REVISION`).

## Workflow

1. HR prepares a run using the existing engine.
2. A draft revision is created from the run's current payslips.
3. HR submits the revision.
   - If reviewers are configured, `PayrollReview` rows are created and notifications are sent.
   - If no reviewer is configured, the revision is auto-approved under the company's explicit no-reviewer configuration.
4. Reviewers approve or reject the exact revision id. Rejection requires a reason.
5. Rejection returns the run to `DRAFT`; HR corrects and creates a new revision.
6. When all configured reviewers approve, the revision is `APPROVED`.
7. Final internal approval requires an `APPROVED` revision and locks it (`LOCKED`) with `lockedAt`.
8. Paid runs and locked revisions cannot be cancelled or silently changed.

## APIs

| Endpoint | Purpose |
|---|---|
| `GET/POST /api/v1/tenant/payroll/runs/[id]/revisions` | List or create a revision |
| `GET/PATCH /api/v1/tenant/payroll/revisions/[id]` | Read a revision, submit, approve or reject |
| `GET /api/v1/tenant/payroll/revisions/[id]/compare?against=<id>` | Employee-level revision comparison |
| `GET/PUT /api/v1/tenant/payroll/reviewers` | Read or configure company reviewers |

Reviewer configuration is stored in `TenantSetting.data.payrollReviewers` and supports `INTERNAL_ACCOUNTANT`, `FINANCE_CONTROLLER` and `EXTERNAL_CA`, up to 10 active reviewers. Reviewer identity is checked against this configuration; server role permissions remain authoritative.

## Tenant isolation and RLS

The new tables are included in `TENANT_OWNED_MODELS`, and migration `11_payroll_revisions_reviews` enables and forces row-level security with tenant policies and grants to `app_user`.

## Tests

`apps/web/tests/payroll-revisions.test.ts` covers snapshot round-trip, deterministic hashing, change sensitivity, employee-level comparison, and added/removed rows.

Regression baseline for payroll/contract suites: 125 passed, 0 failed across 8 files. Full suite after the workflow change: 384 passed, 0 failed.

## Remaining gaps

Phase 1/2 do not yet add:
- UI screens for reviewer management and revision comparison.
- Attachment upload storage; the API currently accepts an `attachmentRef` string only.
- External CA login identity beyond configured tenant-user emails.
- Phase 3 tax-year-aware statutory exports, Phase 4 accounting outputs, or Phase 5 additional payroll modules.
