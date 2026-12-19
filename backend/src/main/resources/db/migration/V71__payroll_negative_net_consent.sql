-- =============================================================================
-- WorkZenHR -- V71: record negative-net consent on payroll run approval (audit P0 #5)
-- =============================================================================
-- Additive only. JSON array of employee ids the approver explicitly consented
-- to negative net pay for at approval time; null when approval waived none.

alter table payroll_runs add column if not exists negative_net_consent text;
