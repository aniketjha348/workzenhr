-- Marketing pricing quotes (frontend pricing-core) subtract included_seats
-- before multiplying by the per-seat rate. The V39 seed bundled 25/100/500
-- "included" seats into paid plans, so the default 10-person live quote
-- computed 0 billable seats and every paid plan displayed as "Free".
--
-- Plans are priced per employee per month in the product copy, so included
-- seats are 0 for all seeded plans. Platform admins can reconfigure this
-- per plan in the console; existing subscription snapshots keep the
-- included_seats they captured at activation.

UPDATE plans SET included_seats = 0 WHERE included_seats > 0;
