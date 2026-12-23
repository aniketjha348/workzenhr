-- Tenant self-serve billing (Phase 2).
--
-- Scheduling/dunning state lives on the one subscription row per tenant;
-- reminder timestamps make the daily lifecycle job idempotent (a stamp is
-- only set after MailPort reports SENT, so a failed send retries). Payment
-- link columns tie a hosted Razorpay Payment Link to its PENDING invoice and
-- record the plan change that is applied only after verified settlement.
--
-- Additive only: existing rows keep today's behaviour (no scheduled change,
-- no pending plan, assignment_source NULL = self-serve/legacy). The tables
-- already have RLS policies (V2); new columns inherit them, so no new policy
-- is created here.

ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS cancel_at_period_end boolean NOT NULL DEFAULT false;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS scheduled_plan_id varchar(255);
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS scheduled_seats integer;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS scheduled_billing_cycle varchar(32);
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS grace_ends_at timestamptz;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS trial_reminder_sent_at timestamptz;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS renewal_reminder_sent_at timestamptz;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS payment_failed_reminder_sent_at timestamptz;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS expiry_reminder_sent_at timestamptz;
ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS assignment_source varchar(32);

ALTER TABLE payments ADD COLUMN IF NOT EXISTS provider_link_id varchar(255);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS pending_plan_id varchar(255);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS pending_seats integer;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS pending_billing_cycle varchar(32);

-- Lifecycle scans subscriptions by period end; scheduled changes are sparse.
CREATE INDEX IF NOT EXISTS idx_subscriptions_period_end
    ON subscriptions (current_period_end);
CREATE INDEX IF NOT EXISTS idx_subscriptions_scheduled_plan
    ON subscriptions (scheduled_plan_id)
    WHERE scheduled_plan_id IS NOT NULL;

-- One gateway payment link settles at most one invoice.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_provider_link_id
    ON payments (provider_link_id)
    WHERE provider_link_id IS NOT NULL;
