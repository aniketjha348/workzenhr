package com.workzenhr.modules.communications.application;

import java.util.List;

/** TS listHelpdeskTickets return shape: {@code { rows, total, page, pageSize, stats }}. */
public record TicketListResponse(
        List<TicketDTO> rows,
        long total,
        int page,
        int pageSize,
        TicketStats stats) {
}
