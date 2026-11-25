-- Ship-readiness fixes: GST, subscription lifecycle, statutory identifiers, LOP days.

-- Subscription lifecycle (seats paid, past-due clock)
ALTER TABLE "subscription" ADD COLUMN "seats" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "subscription" ADD COLUMN "past_due_since" TIMESTAMP(3);

-- GST-compliant payments
ALTER TABLE "payment" ADD COLUMN "base_amount" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "payment" ADD COLUMN "gst_rate" INTEGER NOT NULL DEFAULT 18;
ALTER TABLE "payment" ADD COLUMN "cgst" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "payment" ADD COLUMN "sgst" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "payment" ADD COLUMN "igst" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "payment" ADD COLUMN "place_of_supply" TEXT;
ALTER TABLE "payment" ADD COLUMN "buyer_gstin" TEXT;
ALTER TABLE "payment" ADD COLUMN "tax_json" TEXT;

-- GST snapshot on checkout orders
ALTER TABLE "payment_order" ADD COLUMN "base_amount" INTEGER NOT NULL DEFAULT 0;
ALTER TABLE "payment_order" ADD COLUMN "tax_json" TEXT;

-- Statutory / bank identifiers per employee
ALTER TABLE "employee" ADD COLUMN "pan" TEXT;
ALTER TABLE "employee" ADD COLUMN "uan" TEXT;
ALTER TABLE "employee" ADD COLUMN "pf_number" TEXT;
ALTER TABLE "employee" ADD COLUMN "esi_number" TEXT;
ALTER TABLE "employee" ADD COLUMN "bank_name" TEXT;
ALTER TABLE "employee" ADD COLUMN "bank_account_number" TEXT;
ALTER TABLE "employee" ADD COLUMN "bank_ifsc" TEXT;
ALTER TABLE "employee" ADD COLUMN "tax_regime" TEXT NOT NULL DEFAULT 'NEW';
ALTER TABLE "employee" ADD COLUMN "pt_state" TEXT;

-- Loss-of-pay days carried by an attendance record (unpaid leave / half day)
ALTER TABLE "attendance_record" ADD COLUMN "lop_days" DOUBLE PRECISION NOT NULL DEFAULT 0;

-- Plan catalog: paid tiers must have a real trial, and the unbuilt Enterprise
-- tier is retired from sale. Existing subscriptions keep working (custom codes
-- are treated as platform-managed), but it can no longer be chosen at signup.
UPDATE "plan" SET "trial_days" = 14 WHERE "code" IN ('PROFESSIONAL', 'BUSINESS') AND "trial_days" = 0;
UPDATE "plan" SET "is_active" = false WHERE "code" = 'ENTERPRISE';

-- Leave supports half-days: day counts and balances are fractional
ALTER TABLE "leave_request" ALTER COLUMN "days" TYPE DOUBLE PRECISION;
ALTER TABLE "leave_balance" ALTER COLUMN "entitled" TYPE DOUBLE PRECISION;
ALTER TABLE "leave_balance" ALTER COLUMN "used" TYPE DOUBLE PRECISION;
ALTER TABLE "leave_balance" ALTER COLUMN "carried_over" TYPE DOUBLE PRECISION;

-- Single-use password reset tokens (hashed at rest)
CREATE TABLE "password_reset_token" (
  "id" TEXT NOT NULL,
  "token_hash" TEXT NOT NULL,
  "kind" TEXT NOT NULL,
  "tenant_user_id" TEXT,
  "platform_user_id" TEXT,
  "expires_at" TIMESTAMP(3) NOT NULL,
  "used_at" TIMESTAMP(3),
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "password_reset_token_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "password_reset_token_token_hash_key" ON "password_reset_token"("token_hash");
CREATE INDEX "password_reset_token_tenant_user_id_idx" ON "password_reset_token"("tenant_user_id");
CREATE INDEX "password_reset_token_platform_user_id_idx" ON "password_reset_token"("platform_user_id");
