-- =============================================================================
-- V64: Leave apply depth (supporting-document rule, half-day session)
-- =============================================================================
-- Additive; V1__baseline.sql stays frozen, V2/V12 RLS conventions reused.
--
-- document_required_after_days (leave_type): when set, a request longer than
--   this many counted days must carry a supporting-document reference
--   (leave_request.document_note) or it is rejected on create. NULL preserves
--   the pre-V64 behaviour (no document rule).
-- document_note (leave_request): free-text reference/description of the
--   supporting document. A real file attachment needs the documents module
--   to expose leave-linked uploads (documented deferral in docs/modules/leave.md).
-- half_day_session (leave_request): AM | PM for a half-day request. Purely
--   descriptive (the balance debit is 0.5 either way); NULL on legacy rows and
--   on whole-day requests, so pre-V64 clients keep working unchanged.
-- =============================================================================

ALTER TABLE leave_type
    ADD COLUMN IF NOT EXISTS document_required_after_days integer;

ALTER TABLE leave_type
    ADD CONSTRAINT leave_type_document_required_after_days_check
        CHECK (document_required_after_days IS NULL OR document_required_after_days >= 0);

COMMENT ON COLUMN leave_type.document_required_after_days IS
    'V64: requests longer than this many days require a supporting-document reference; NULL = no rule.';

ALTER TABLE leave_request
    ADD COLUMN IF NOT EXISTS half_day_session varchar(2),
    ADD COLUMN IF NOT EXISTS document_note text;

ALTER TABLE leave_request
    ADD CONSTRAINT leave_request_half_day_session_check
        CHECK (half_day_session IS NULL OR half_day_session IN ('AM', 'PM')),
    ADD CONSTRAINT leave_request_half_day_session_requires_half_day_check
        CHECK (half_day_session IS NULL OR half_day = true);

COMMENT ON COLUMN leave_request.half_day_session IS
    'V64: AM/PM for a half-day request (descriptive; the debit is 0.5 either way).';
COMMENT ON COLUMN leave_request.document_note IS
    'V64: supporting-document reference/description supplied when the leave type requires one.';
