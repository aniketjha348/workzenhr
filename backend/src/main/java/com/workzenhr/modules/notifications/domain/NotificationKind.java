package com.workzenhr.modules.notifications.domain;

import java.util.Arrays;
import java.util.List;

/**
 * Known notification kinds from the TS preferences route
 * ({@code KINDS} in {@code api/notifications/preferences/route.ts}).
 * The persisted {@code Notification.kind} stays a plain {@code String}
 * (Prisma default {@code "INFO"}), so unknown/future kinds never break
 * stored rows; this enum is only the preferences allow-list/defaults set.
 */
public enum NotificationKind {
    INFO,
    LEAVE,
    PAYROLL,
    RECRUITMENT,
    PERFORMANCE,
    SYSTEM,
    ANNOUNCEMENT,
    ATTENDANCE,
    DOCUMENT;

    public static List<String> allNames() {
        return Arrays.stream(values()).map(Enum::name).toList();
    }

    public static boolean isKnown(String kind) {
        if (kind == null) {
            return false;
        }
        for (NotificationKind value : values()) {
            if (value.name().equals(kind)) {
                return true;
            }
        }
        return false;
    }
}
