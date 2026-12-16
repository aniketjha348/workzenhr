package com.workzenhr.platform.tenant;

/**
 * One "notify the holders of a permission" request.
 *
 * @param tenantId      server-derived tenant id
 * @param permission    permission code whose holders receive the row
 * @param title         short title
 * @param body          body text
 * @param kind          notification kind (null → delivery default {@code SYSTEM});
 *                      must be a known kind so preferences can mute it
 * @param link          in-app link (null → delivery default)
 * @param excludeUserId user to skip (usually the acting user), may be null
 */
public record PermissionNotification(
        String tenantId,
        String permission,
        String title,
        String body,
        String kind,
        String link,
        String excludeUserId) {
}
