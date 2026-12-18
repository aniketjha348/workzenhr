-- BILL-01: verified renewal settlement.
--
-- Gateway identifiers on payment rows make settlement idempotent: one
-- Razorpay payment id settles at most once (partial unique index), and the
-- pending order id maps a gateway order back to the invoice row created when
-- the order was priced server-side.
ALTER TABLE payments ADD COLUMN IF NOT EXISTS provider_order_id varchar(255);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS provider_payment_id varchar(255);

CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_provider_payment_id
    ON payments (provider_payment_id)
    WHERE provider_payment_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payments_provider_order
    ON payments (provider_order_id);
