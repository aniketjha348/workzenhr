-- Default plan catalog so a fresh deployment can actually sell/provision.
--
-- Before this migration the plans table started empty: the public pricing /
-- signup pages fell back to the hardcoded FALLBACK_PLANS list, but
-- TenantEntitlementPort.provisionTrial() looks the planKey up in the DB and
-- correctly refused unknown keys — so the first self-serve signup (and the
-- operator create-tenant wizard) failed with "plan does not exist" until an
-- operator manually created plans in the platform console.
--
-- Values mirror the frontend signup fallback (starter free, professional
-- 149, business 249, enterprise 499 INR) and the module catalog rule
-- "starter = attendance + leave, every other plan = full legacy set"
-- (modules NULL means "all legacy feature modules"). Pricing model is
-- paise-exact FIXED_PER_SEAT with no tiers. ON CONFLICT keeps an existing,
-- already-configured plan row untouched (operators may have repriced it).

INSERT INTO plans (
    id, key, name, description, features, price_monthly, price_yearly,
    max_employees, is_active, is_popular, sort_order, pricing_model,
    per_seat_monthly_paise, per_seat_yearly_paise, included_seats, max_seats,
    annual_policy, tiers_json, modules, version, created_at, updated_at
) VALUES
(
    'plan_starter', 'starter', 'Starter',
    'Everything a small team needs to run HR records, attendance and leave.',
    '["Up to 10 employees","Employee management","Attendance & leave","Announcements","Employee self-service"]',
    0, 0, 10, true, false, 1, 'FIXED_PER_SEAT',
    0, 0, 10, 10, 'TWELVE_MONTHS', '[]', '["attendance","leave"]', 0, NOW(), NOW()
),
(
    'plan_professional', 'professional', 'Professional',
    'Payroll, recruitment, performance and documents for a growing company.',
    '["Everything in Starter","Payroll & payslips","Recruitment pipeline","Performance reviews","Documents & reports"]',
    149, 1490, 100, true, true, 2, 'FIXED_PER_SEAT',
    0, 0, 25, 100, 'TWO_MONTHS_FREE', '[]', NULL, 0, NOW(), NOW()
),
(
    'plan_business', 'business', 'Business',
    'Custom roles, advanced analytics and room for 500 employees.',
    '["Everything in Professional","Custom roles","Advanced analytics","Up to 500 employees","Priority support"]',
    249, 2490, 500, true, false, 3, 'FIXED_PER_SEAT',
    0, 0, 100, 500, 'TWO_MONTHS_FREE', '[]', NULL, 0, NOW(), NOW()
),
(
    'plan_enterprise', 'enterprise', 'Enterprise',
    'Role-based access, audit exports, custom domain and dedicated success.',
    '["Everything in Business","Role-based access & audit exports","Custom domain","Dedicated success manager","Unlimited employees"]',
    499, 4990, 100000, true, false, 4, 'FIXED_PER_SEAT',
    0, 0, 500, 100000, 'CUSTOM', '[]', NULL, 0, NOW(), NOW()
)
ON CONFLICT (key) DO NOTHING;
