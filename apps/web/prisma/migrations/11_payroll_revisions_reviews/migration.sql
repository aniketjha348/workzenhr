-- Payroll revision history and reviewer workflow.
-- Existing payroll runs and payslips are preserved unchanged.

ALTER TYPE "PayrollRunStatus" ADD VALUE IF NOT EXISTS 'IN_REVIEW';

CREATE TYPE "PayrollRevisionStatus" AS ENUM ('DRAFT', 'SUBMITTED', 'REJECTED', 'APPROVED', 'LOCKED');
CREATE TYPE "PayrollReviewStatus" AS ENUM ('PENDING', 'APPROVED', 'REJECTED');
CREATE TYPE "PayrollReviewerType" AS ENUM ('INTERNAL_ACCOUNTANT', 'FINANCE_CONTROLLER', 'EXTERNAL_CA');

CREATE TABLE "payroll_revision" (
    "id" TEXT NOT NULL,
    "tenant_id" TEXT NOT NULL,
    "payroll_run_id" TEXT NOT NULL,
    "version" INTEGER NOT NULL,
    "status" "PayrollRevisionStatus" NOT NULL DEFAULT 'DRAFT',
    "snapshot" TEXT NOT NULL,
    "snapshot_hash" TEXT NOT NULL,
    "change_summary" TEXT,
    "prepared_by" TEXT NOT NULL,
    "submitted_at" TIMESTAMP(3),
    "approved_by" TEXT,
    "approved_at" TIMESTAMP(3),
    "rejected_by" TEXT,
    "rejected_at" TIMESTAMP(3),
    "rejection_reason" TEXT,
    "locked_at" TIMESTAMP(3),
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "payroll_revision_pkey" PRIMARY KEY ("id")
);

CREATE TABLE "payroll_review" (
    "id" TEXT NOT NULL,
    "tenant_id" TEXT NOT NULL,
    "revision_id" TEXT NOT NULL,
    "reviewer_type" "PayrollReviewerType" NOT NULL,
    "reviewer_email" TEXT NOT NULL,
    "status" "PayrollReviewStatus" NOT NULL DEFAULT 'PENDING',
    "decision_at" TIMESTAMP(3),
    "reason" TEXT,
    "comment" TEXT,
    "attachment_ref" TEXT,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "payroll_review_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX "payroll_revision_tenant_id_payroll_run_id_version_key"
    ON "payroll_revision"("tenant_id", "payroll_run_id", "version");
CREATE INDEX "payroll_revision_tenant_id_payroll_run_id_idx"
    ON "payroll_revision"("tenant_id", "payroll_run_id");
CREATE INDEX "payroll_review_tenant_id_revision_id_idx"
    ON "payroll_review"("tenant_id", "revision_id");

ALTER TABLE "payroll_revision" ADD CONSTRAINT "payroll_revision_tenant_id_fkey"
    FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "payroll_revision" ADD CONSTRAINT "payroll_revision_payroll_run_id_fkey"
    FOREIGN KEY ("payroll_run_id") REFERENCES "payroll_run"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "payroll_review" ADD CONSTRAINT "payroll_review_tenant_id_fkey"
    FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "payroll_review" ADD CONSTRAINT "payroll_review_revision_id_fkey"
    FOREIGN KEY ("revision_id") REFERENCES "payroll_revision"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- RLS: tenant-scoped tables must be protected like other tenant-owned models.
ALTER TABLE "payroll_revision" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "payroll_revision" FORCE ROW LEVEL SECURITY;
ALTER TABLE "payroll_review" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "payroll_review" FORCE ROW LEVEL SECURITY;

CREATE POLICY "tenant_isolation_payroll_revision" ON "payroll_revision"
    USING ("tenant_id" = current_setting('app.tenant_id', true))
    WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));
CREATE POLICY "tenant_isolation_payroll_review" ON "payroll_review"
    USING ("tenant_id" = current_setting('app.tenant_id', true))
    WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON "payroll_revision" TO workzenhr_app, workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON "payroll_review" TO workzenhr_app, workzenhr_platform;
