package com.workzenhr.platform.tenant;

/**
 * Foundation port for "notify every holder of this permission". The
 * notifications module owns holder resolution (built-in role table plus
 * custom-role grants), preference muting and realtime push; modules that must
 * not import it (recruitment, communications, …) call this port.
 */
public interface PermissionNotificationPort {

    /** Best-effort fan-out; never throws into the caller's business transaction. */
    void notifyPermissionHolders(PermissionNotification request);
}
