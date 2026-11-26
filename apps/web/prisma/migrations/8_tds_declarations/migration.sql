-- Employee-declared annual tax-saving deductions (OLD regime TDS accuracy).
ALTER TABLE "employee" ADD COLUMN "tds_declarations" TEXT NOT NULL DEFAULT '{}';
