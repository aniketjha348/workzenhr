CREATE TABLE "payment_order" (
  "order_id" TEXT NOT NULL,
  "tenant_id" TEXT NOT NULL,
  "plan_id" TEXT NOT NULL,
  "billing_cycle" "BillingCycle" NOT NULL,
  "seats" INTEGER NOT NULL,
  "amount" INTEGER NOT NULL,
  "subscription_id" TEXT,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "expires_at" TIMESTAMP(3) NOT NULL,
  "consumed_at" TIMESTAMP(3),
  CONSTRAINT "payment_order_pkey" PRIMARY KEY ("order_id")
);

CREATE INDEX "payment_order_tenant_id_expires_at_idx" ON "payment_order" ("tenant_id", "expires_at");
ALTER TABLE "payment_order" ADD CONSTRAINT "payment_order_tenant_id_fkey" FOREIGN KEY ("tenant_id") REFERENCES "tenant"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "payment_order" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "payment_order" FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON "payment_order" USING ("tenant_id" = current_setting('app.tenant_id', true)) WITH CHECK ("tenant_id" = current_setting('app.tenant_id', true));
GRANT SELECT, INSERT, UPDATE, DELETE ON "payment_order" TO workzenhr_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON "payment_order" TO workzenhr_platform;
