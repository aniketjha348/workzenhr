package com.workzenhr.platform.tenant;

/**
 * One employee notification request.
 *
 * @param tenantId   server-derived tenant id
 * @param employeeId employee whose linked login receives the row
 * @param title      short title
 * @param body       body text
 * @param kind       notification kind (null → the delivery default {@code SYSTEM})
 * @param link       in-app link (null → the delivery default {@code #/app/ess})
 */
public record EmployeeNotification(
        String tenantId,
        String employeeId,
        String title,
        String body,
        String kind,
        String link) {
}
