-- Paid-period immutability: stamp the salary structure version each payslip
-- was computed from, so paid history can never be silently rewritten by a
-- same-date structure re-save.
ALTER TABLE "payslip" ADD COLUMN "structure_id" TEXT;
ALTER TABLE "payslip" ADD FOREIGN KEY ("structure_id") REFERENCES "salary_structure"("id") ON DELETE SET NULL ON UPDATE CASCADE;
