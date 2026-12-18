-- Payroll payment hold (issue #106): a per-employee hold defers one payment
-- without pretending the bank failed. payment_status stores 'HELD'; the
-- reason is kept apart from payment_failure_reason so a hold is never
-- mistaken for a rejected transfer. Cleared when the hold is released
-- (record-payment without the hold) or the run is reversed.
ALTER TABLE payroll_payslips ADD COLUMN IF NOT EXISTS payment_hold_reason text;
