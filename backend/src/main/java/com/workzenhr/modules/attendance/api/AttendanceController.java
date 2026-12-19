package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.AttendanceMeQuery;
import com.workzenhr.modules.attendance.application.AttendancePeriodLockResponse;
import com.workzenhr.modules.attendance.application.AttendancePeriodLockService;
import com.workzenhr.modules.attendance.application.AttendanceRecordActorContext;
import com.workzenhr.modules.attendance.application.AttendanceRecordListQuery;
import com.workzenhr.modules.attendance.application.AttendanceRecordListResponse;
import com.workzenhr.modules.attendance.application.AttendanceRecordService;
import com.workzenhr.modules.attendance.application.AttendanceSummaryQuery;
import com.workzenhr.modules.attendance.application.AttendanceSummaryResponse;
import com.workzenhr.modules.attendance.application.MyAttendanceResponse;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/v1/tenant/attendance[/me|/summary] (TS: api/attendance/route.ts,
 * me/route.ts, summary/route.ts).
 *
 * <p>Tenant, caller employee and the resolved permission set now come from the
 * authenticated session (master prompt §5.1/§8) instead of
 * {@code X-Tenant-Id}/{@code X-Employee-Id}/{@code X-Permissions}. The service
 * keeps applying {@code attendance:read_all} semantics and self-scoping for
 * callers that only hold self-service access.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance")
public class AttendanceController {

    private final AttendanceRecordService attendanceRecordService;
    private final AttendancePeriodLockService attendancePeriodLockService;
    private final CurrentUserProvider currentUserProvider;

    public AttendanceController(AttendanceRecordService attendanceRecordService,
                                AttendancePeriodLockService attendancePeriodLockService,
                                CurrentUserProvider currentUserProvider) {
        this.attendanceRecordService = attendanceRecordService;
        this.attendancePeriodLockService = attendancePeriodLockService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<AttendanceRecordListResponse> listAttendanceRecords(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) AttendanceStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        AttendanceRecordActorContext context = context(currentUserProvider.requireTenantUser());
        AttendanceRecordListQuery query =
                new AttendanceRecordListQuery(date, from, to, employeeId, status, page, pageSize);
        return ApiResponse.ok(attendanceRecordService.listAttendanceRecords(context, query));
    }

    @GetMapping("/me")
    public ApiResponse<MyAttendanceResponse> getMyAttendance(
            @RequestParam(required = false) String month) {
        AttendanceRecordActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(
                attendanceRecordService.getMyAttendance(context, new AttendanceMeQuery(month)));
    }

    @GetMapping("/summary")
    public ApiResponse<AttendanceSummaryResponse> getAttendanceSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        AttendanceRecordActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(attendanceRecordService.getAttendanceSummary(
                context, new AttendanceSummaryQuery(from, to)));
    }

    @GetMapping("/period-locks")
    public ApiResponse<AttendancePeriodLockResponse> getPeriodLocks(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(attendancePeriodLockService.periodLocks(user.tenantId(), from, to));
    }

    private static AttendanceRecordActorContext context(CurrentUser user) {
        return new AttendanceRecordActorContext(
                user.tenantId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : user.permissions());
    }
}
