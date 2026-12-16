package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Seeds a new workspace's leave policy with a small, editable default set
 * (Casual / Sick / Earned) so employees can request leave on day one instead
 * of facing an empty Leave policy screen.
 *
 * <p>Lives in the tenant foundation: the provisioning adapter is
 * platformadmin-owned and must not import the leave module. The adapter lives
 * in leave infrastructure and runs inside the caller's transaction. Seeding is
 * a no-op when the tenant already has any live leave type (idempotent replay,
 * or an operator who configured the policy first).
 */
public interface LeaveDefaultsPort {

    /** One seeded default type. */
    record SeededLeaveType(String code, String name) {
    }

    /** Seeds the defaults and returns what was created (empty when skipped). */
    List<SeededLeaveType> seedDefaults(String tenantId);
}
