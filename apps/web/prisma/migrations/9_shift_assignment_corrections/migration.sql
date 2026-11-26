-- Shift assignment per employee + attendance correction request workflow.
ALTER TABLE "employee" ADD COLUMN "shift_id" TEXT;
ALTER TABLE "employee" ADD FOREIGN KEY ("shift_id") REFERENCES "shift"("id") ON DELETE SET NULL ON UPDATE CASCADE;

CREATE TABLE "attendance_correction" (
    "id" TEXT NOT NULL PRIMARY KEY,
    "tenant_id" TEXT NOT NULL,
    "employee_id" TEXT NOT NULL,
    "date" TEXT NOT NULL,
    "requested_check_in" TEXT,
    "requested_check_out" TEXT,
    "requested_status" TEXT NOT NULL,
    "reason" TEXT NOT NULL,
    "status" TEXT NOT NULL DEFAULT 'PENDING',
    "requested_by" TEXT NOT NULL,
    "decided_by" TEXT,
    "decision_note" TEXT,
    "decided_at" TIMESTAMP(3),
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "attendance_correction_tenant_id_fkey" FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT "attendance_correction_employee_id_fkey" FOREIGN KEY ("employee_id") REFERENCES "employee"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX "attendance_correction_tenant_id_status_idx" ON "attendance_correction"("tenant_id", "status");

-- Tenant-isolated RLS, same policy shape as every other tenant table.
ALTER TABLE "attendance_correction" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "attendance_correction" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON "attendance_correction" USING ("tenant_id" = current_setting('app.tenant_id', true)) WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));
GRANT SELECT, INSERT, UPDATE, DELETE ON "attendance_correction" TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON "attendance_correction" TO workzenhr_platform;
