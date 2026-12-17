-- =============================================================================
-- WorkZenHR -- V53: optional geo-location on self attendance punches
-- =============================================================================
-- Additive only. Coordinates/accuracy are nullable: punches without location
-- (biometric devices, kiosks, denied browser permission) stay valid. Stored
-- per punch side so a day's check-in and check-out can come from different
-- places.
-- =============================================================================

ALTER TABLE attendance_record
    ADD COLUMN IF NOT EXISTS check_in_latitude      double precision,
    ADD COLUMN IF NOT EXISTS check_in_longitude     double precision,
    ADD COLUMN IF NOT EXISTS check_in_accuracy_m    double precision,
    ADD COLUMN IF NOT EXISTS check_out_latitude     double precision,
    ADD COLUMN IF NOT EXISTS check_out_longitude    double precision,
    ADD COLUMN IF NOT EXISTS check_out_accuracy_m   double precision;
