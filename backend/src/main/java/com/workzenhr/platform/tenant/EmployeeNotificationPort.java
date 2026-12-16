package com.workzenhr.platform.tenant;

/**
 * Foundation port for "notify the login linked to this employee". The
 * notifications module owns the row/preference/realtime logic; modules that
 * must not import it (lifecycle, billing, …) call this port instead.
 */
public interface EmployeeNotificationPort {

    /**
     * Delivers one in-app notification to the employee's linked login.
     * Silent no-op when the employee has no login, is in another tenant, or
     * muted the kind — exactly like {@code notifyEmployeeUser} in the
     * notifications module.
     */
    void notifyEmployee(EmployeeNotification request);
}
