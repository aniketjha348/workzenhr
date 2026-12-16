package com.workzenhr.modules.leave.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveBalanceQuery;
import com.workzenhr.modules.leave.application.LeaveBalanceService;
import com.workzenhr.modules.leave.application.LeaveBalancesResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of api/leave/balances/route.ts: GET balances (self unless
 * leave:read_all - enforced in the service impl).
 */
@RestController
@RequestMapping("/api/v1/tenant/leave/balances")
@Validated
public class LeaveBalanceController {

    private final LeaveBalanceService leaveBalanceService;
    private final ActorContextSupport actorContextSupport;

    public LeaveBalanceController(LeaveBalanceService leaveBalanceService,
                                  ActorContextSupport actorContextSupport) {
        this.leaveBalanceService = leaveBalanceService;
        this.actorContextSupport = actorContextSupport;
    }

    /** GET /api/v1/tenant/leave/balances?year=&amp;employeeId= */
    @GetMapping
    public ApiResponse<LeaveBalancesResponse> getBalances(
            @RequestParam(required = false) @Min(2000) @Max(2200) Integer year,
            @RequestParam(required = false) @Size(max = 64) String employeeId) {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(
                leaveBalanceService.getLeaveBalances(ctx, new LeaveBalanceQuery(year, employeeId)));
    }
}
