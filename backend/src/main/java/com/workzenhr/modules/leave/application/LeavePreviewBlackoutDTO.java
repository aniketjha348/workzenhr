package com.workzenhr.modules.leave.application;

/** A blackout range the previewed request dates intersect. */
public record LeavePreviewBlackoutDTO(String dateFrom, String dateTo, String reason) {
}
