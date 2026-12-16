package com.workzenhr.platform.tenant;

/**
 * Seeds a new workspace's attendance baseline: one default shift and the
 * current year's national holidays, so check-in/out and the holiday calendar
 * work before HR configures anything.
 *
 * <p>Lives in the tenant foundation: the provisioning adapter is
 * platformadmin-owned and must not import the attendance module. The adapter
 * lives in attendance infrastructure and runs inside the caller's
 * transaction. Non-destructive: an existing shift set is left alone, and
 * holidays are only seeded when the tenant has none for the current year.
 */
public interface AttendanceDefaultsPort {

    /** The default shift (created or pre-existing). */
    record ShiftDefaults(String shiftId, String shiftName) {
    }

    ShiftDefaults seedDefaults(String tenantId);
}
