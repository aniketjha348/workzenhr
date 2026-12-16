package com.workzenhr.modules.notifications.application;

import java.util.List;

/**
 * TS list route returns two shapes: non-paginated {@code {rows, unread}}
 * and paginated {@code {rows, unread, total, page, pageSize}}. One record
 * carries both; {@code total}/{@code page}/{@code pageSize} are null in
 * non-paginated mode (page present or unreadOnly present => paginated).
 */
public record NotificationListResult(
        List<NotificationDTO> rows,
        long unread,
        Long total,
        Integer page,
        Integer pageSize
) {
}
