-- V39 seeded the legacy rupee columns (149/249/499) but left the canonical
-- per-seat rates at 0. The pricing engine (frontend pricing-core) prefers the
-- per-seat rates, so every paid plan quoted as "Free". Backfill them from the
-- legacy columns with the same values the frontend fallback catalog uses
-- (legacyPricing: rupees * 100), leaving genuinely free plans untouched.

UPDATE plans
SET per_seat_monthly_paise = price_monthly * 100,
    per_seat_yearly_paise  = price_yearly * 100
WHERE per_seat_monthly_paise = 0
  AND price_monthly > 0;
