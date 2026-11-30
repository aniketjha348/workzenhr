-- Pure payroll engine core modules: salary templates, per-employee pay run
-- items, and statutory filing evidence. Existing runs and payslips unchanged.

ALTER TYPE "PayrollRunStatus" ADD VALUE IF NOT EXISTS 'LOCKED';

CREATE TYPE "PayRunItemStatus" AS ENUM ('ACTIVE', 'SKIPPED', 'HELD');
CREATE TYPE "StatutoryFilingKind" AS ENUM ('EPF_ECR', 'ESIC', 'PT', 'TDS');
CREATE TYPE "StatutoryFilingStatus" AS ENUM ('PREPARED', 'FILED', 'ACKNOWLEDGED');

CREATE TABLE "salary_template" (
    "id" TEXT NOT NULL,
    "tenant_id" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "grade" TEXT,
    "role" TEXT,
    "gross_monthly" INTEGER NOT NULL,
    "formula" TEXT NOT NULL DEFAULT '{}',
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,
    CONSTRAINT "salary_template_pkey" PRIMARY KEY ("id")
);

CREATE TABLE "pay_run_item" (
    "id" TEXT NOT NULL,
    "tenant_id" TEXT NOT NULL,
    "payroll_run_id" TEXT NOT NULL,
    "employee_id" TEXT NOT NULL,
    "status" "PayRunItemStatus" NOT NULL DEFAULT 'ACTIVE',
    "paid_days" INTEGER,
    "lop_days" DECIMAL(6,2),
    "overtime" INTEGER,
    "adjustments" TEXT NOT NULL DEFAULT '[]',
    "variance_pct" DECIMAL(7,2),
    "flags" TEXT NOT NULL DEFAULT '[]',
    "note" TEXT,
    "updated_at" TIMESTAMP(3) NOT NULL,
    CONSTRAINT "pay_run_item_pkey" PRIMARY KEY ("id")
);

CREATE TABLE "statutory_filing" (
    "id" TEXT NOT NULL,
    "tenant_id" TEXT NOT NULL,
    "payroll_run_id" TEXT NOT NULL,
    "kind" "StatutoryFilingKind" NOT NULL,
    "status" "StatutoryFilingStatus" NOT NULL DEFAULT 'PREPARED',
    "period" TEXT NOT NULL,
    "file_ref" TEXT,
    "trrn" TEXT,
    "ack_number" TEXT,
    "note" TEXT,
    "filed_at" TIMESTAMP(3),
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "statutory_filing_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX "salary_template_tenant_id_name_key" ON "salary_template"("tenant_id", "name");
CREATE INDEX "salary_template_tenant_id_grade_role_idx" ON "salary_template"("tenant_id", "grade", "role");
CREATE UNIQUE INDEX "pay_run_item_tenant_id_payroll_run_id_employee_id_key" ON "pay_run_item"("tenant_id", "payroll_run_id", "employee_id");
CREATE INDEX "pay_run_item_tenant_id_payroll_run_id_status_idx" ON "pay_run_item"("tenant_id", "payroll_run_id", "status");
CREATE UNIQUE INDEX "statutory_filing_tenant_id_payroll_run_id_kind_period_key" ON "statutory_filing"("tenant_id", "payroll_run_id", "kind", "period");
CREATE INDEX "statutory_filing_tenant_id_period_status_idx" ON "statutory_filing"("tenant_id", "period", "status");

ALTER TABLE "salary_template" ADD CONSTRAINT "salary_template_tenant_id_fkey" FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "pay_run_item" ADD CONSTRAINT "pay_run_item_tenant_id_fkey" FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "pay_run_item" ADD CONSTRAINT "pay_run_item_payroll_run_id_fkey" FOREIGN KEY ("payroll_run_id") REFERENCES "payroll_run"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "pay_run_item" ADD CONSTRAINT "pay_run_item_employee_id_fkey" FOREIGN KEY ("employee_id") REFERENCES "employee"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "statutory_filing" ADD CONSTRAINT "statutory_filing_tenant_id_fkey" FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "statutory_filing" ADD CONSTRAINT "statutory_filing_payroll_run_id_fkey" FOREIGN KEY ("payroll_run_id") REFERENCES "payroll_run"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

ALTER TABLE "salary_template" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "salary_template" FORCE ROW LEVEL SECURITY;
ALTER TABLE "pay_run_item" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "pay_run_item" FORCE ROW LEVEL SECURITY;
ALTER TABLE "statutory_filing" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "statutory_filing" FORCE ROW LEVEL SECURITY;

CREATE POLICY "tenant_isolation_salary_template" ON "salary_template"
    USING ("tenant_id" = current_setting('app.tenant_id', true))
    WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));
CREATE POLICY "tenant_isolation_pay_run_item" ON "pay_run_item"
    USING ("tenant_id" = current_setting('app.tenant_id', true))
    WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));
CREATE POLICY "tenant_isolation_statutory_filing" ON "statutory_filing"
    USING ("tenant_id" = current_setting('app.tenant_id', true))
    WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));

GRANT SELECT, INSERT, UPDATE, DELETE ON "salary_template" TO workzenhr_app, workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON "pay_run_item" TO workzenhr_app, workzenhr_platform;
GRANT SELECT, INSERT, UPDATE, DELETE ON "statutory_filing" TO workzenhr_app, workzenhr_platform;
