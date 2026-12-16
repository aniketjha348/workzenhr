package com.workzenhr.modules.leave.application;

/** Approved-leave entry on a calendar day (clipped to the month). */
public record CalendarLeaveDTO(String employeeName, String leaveTypeName, String colorKey) {
}
