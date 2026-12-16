package com.workzenhr.modules.leave.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveCalendarQuery;
import com.workzenhr.modules.leave.application.LeaveCalendarResponse;
import com.workzenhr.modules.leave.application.LeaveCalendarService;
import jakarta.validation.constraints.Pattern;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of api/leave/calendar/route.ts: GET calendar.
 *
 * <p>Requires {@code leave:read_all} (or OWNER's {@code "*"}), enforced in
 * {@code LeaveCalendarServiceImpl#getLeaveCalendar} so the gate travels with
 * the service rather than depending on this controller being the only caller.
 * The calendar exposes colleagues' approved leave dates, so a plain employee
 * gets 403 {@code FORBIDDEN}.
 */
@RestController
@RequestMapping("/api/v1/tenant/leave/calendar")
@Validated
public class LeaveCalendarController {

    private final LeaveCalendarService leaveCalendarService;
    private final ActorContextSupport actorContextSupport;

    public LeaveCalendarController(LeaveCalendarService leaveCalendarService,
                                   ActorContextSupport actorContextSupport) {
        this.leaveCalendarService = leaveCalendarService;
        this.actorContextSupport = actorContextSupport;
    }

    /** GET /api/v1/tenant/leave/calendar?month=YYYY-MM */
    @GetMapping
    public ApiResponse<LeaveCalendarResponse> getCalendar(
            @RequestParam(required = false)
                    @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "Expected YYYY-MM") String month) {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(
                leaveCalendarService.getLeaveCalendar(ctx, new LeaveCalendarQuery(month)));
    }
}
