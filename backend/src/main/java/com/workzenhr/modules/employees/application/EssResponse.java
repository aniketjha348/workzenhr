package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * GET /ess payload (EssPage.tsx EssDTO; ess/route.ts). Strictly self-scoped to
 * the caller's employee id. Cross-module sections (attendance, leave, payroll,
 * communications, holidays) are employees-local summary DTOs mirroring those
 * modules' wire shapes — replace with shared contracts when they exist.
 */
public record EssResponse(
        EssAttendanceDTO todayAttendance,
        List<LeaveBalanceDTO> balances,
        List<EssLeaveRequestDTO> myRequests,
        List<EssPayslipDTO> payslips,
        List<EssAnnouncementDTO> announcements,
        List<EssHolidayDTO> holidays,
        EssProfileDTO profile) {

    public EssResponse {
        balances = balances == null ? List.of() : List.copyOf(balances);
        myRequests = myRequests == null ? List.of() : List.copyOf(myRequests);
        payslips = payslips == null ? List.of() : List.copyOf(payslips);
        announcements = announcements == null ? List.of() : List.copyOf(announcements);
        holidays = holidays == null ? List.of() : List.copyOf(holidays);
    }
}
