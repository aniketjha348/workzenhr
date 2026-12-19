-- =============================================================================
-- WorkZenHR -- V60: attendance correction evidence (issue #109)
-- =============================================================================
-- A correction request may point at supporting evidence (a screenshot, mail,
-- or document link) so reviewers can decide with the same context the
-- employee had. The link is an http(s) URL; binary uploads await a shared
-- attachment service and are documented as deferred in docs/modules/attendance.md.
ALTER TABLE attendance_correction ADD COLUMN IF NOT EXISTS evidence_url varchar(500);

ALTER TABLE attendance_correction ADD CONSTRAINT attendance_correction_evidence_url_check
    CHECK (evidence_url IS NULL OR evidence_url ~ '^https?://');
