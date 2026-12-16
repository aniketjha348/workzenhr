package com.workzenhr.modules.communications.application;

import java.util.List;

/** TS listAnnouncements return shape: {@code { rows, total, page, pageSize }}. */
public record AnnouncementListResponse(
        List<AnnouncementDTO> rows,
        long total,
        int page,
        int pageSize) {
}
