package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.MyScheduleActorContext;
import com.workzenhr.modules.attendance.application.MyScheduleQuery;
import com.workzenhr.modules.attendance.application.MyScheduleResponse;
import com.workzenhr.modules.attendance.application.MyScheduleService;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/v1/tenant/attendance/my-schedule?from=&amp;to= (#66) — the signed-in
 * employee's own assigned shift schedule, resolved server-side from
 * effective-dated assignments. Available to every signed-in tenant user with a
 * linked employee profile (no shift-management permission); manager
 * scheduling lives under /shifts/assignments and stays permission-gated.
 * Tenant and employee come from the session only.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance")
public class MyScheduleController {

    private final MyScheduleService myScheduleService;
    private final CurrentUserProvider currentUserProvider;

    public MyScheduleController(MyScheduleService myScheduleService,
                                CurrentUserProvider currentUserProvider) {
        this.myScheduleService = myScheduleService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/my-schedule")
    public ApiResponse<MyScheduleResponse> getMySchedule(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        CurrentUser user = currentUserProvider.requireTenantUser();
        MyScheduleActorContext context = new MyScheduleActorContext(user.tenantId(), user.employeeId());
        return ApiResponse.ok(myScheduleService.getMySchedule(context, new MyScheduleQuery(from, to)));
    }
}
