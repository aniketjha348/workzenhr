-- V10 — tenant audit log must hold complete context, never a truncated summary.
--
-- V1 sized tenant_audit_log.summary to varchar(255) and metadata to
-- varchar(255). Business audit rows now carry a human summary plus structured
-- metadata (lifecycle probation/exit settlements, reports exports, ...), and a
-- longer value made the whole audited transaction fail with a 22001 error —
-- losing the business change because the audit row did not fit. Widening is
-- additive: no data rewrite, no constraint change, RLS and the append-only
-- trigger (both column-agnostic) keep applying unchanged.
alter table tenant_audit_log alter column summary type varchar(512);
alter table tenant_audit_log alter column metadata type text;
