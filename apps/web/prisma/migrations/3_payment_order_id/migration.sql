ALTER TABLE "payment" ADD COLUMN "provider_order_id" TEXT;
CREATE UNIQUE INDEX "payment_provider_order_id_key" ON "payment" ("provider_order_id");
