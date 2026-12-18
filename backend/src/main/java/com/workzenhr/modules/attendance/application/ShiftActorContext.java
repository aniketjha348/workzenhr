package com.workzenhr.modules.attendance.application;

import java.util.List;

/**
 * Mirrors TS {@code ShiftActorContext} (shift.service), plus the session
 * permission list so reads can decide whether workspace-wide payload parts
 * (the employee roster block) may be disclosed.
 */
public record ShiftActorContext(String tenantId, String actorEmail, String actorRole,
                                List<String> permissions) {

    public ShiftActorContext {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    /** Legacy/embedding form without permissions: nothing workspace-wide is granted. */
    public ShiftActorContext(String tenantId, String actorEmail, String actorRole) {
        this(tenantId, actorEmail, actorRole, List.of());
    }
}
