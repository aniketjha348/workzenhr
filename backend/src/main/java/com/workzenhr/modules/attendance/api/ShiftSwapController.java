package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.ShiftSwapCreateRequest;
import com.workzenhr.modules.attendance.application.ShiftSwapDecideRequest;
import com.workzenhr.modules.attendance.application.ShiftSwapListResponse;
import com.workzenhr.modules.attendance.application.ShiftSwapQuery;
import com.workzenhr.modules.attendance.application.ShiftSwapResponse;
import com.workzenhr.modules.attendance.application.ShiftSwapService;
import com.workzenhr.modules.attendance.application.SwapActorContext;
import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/attendance/shift-swaps (V13). Create/list are available to
 * signed-in users (the service self-scopes the list and pins the requester to
 * the session employee); deciding requires {@code attendance:manage_shifts},
 * mirroring ShiftController. Actor identity comes from the session only.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/shift-swaps")
public class ShiftSwapController {

    private static final String MANAGE = "attendance:manage_shifts";

    private final ShiftSwapService shiftSwapService;
    private final CurrentUserProvider currentUserProvider;

    public ShiftSwapController(ShiftSwapService shiftSwapService,
                               CurrentUserProvider currentUserProvider) {
        this.shiftSwapService = shiftSwapService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<ShiftSwapListResponse> listSwaps(
            @RequestParam(required = false) ShiftSwapStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        SwapActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(shiftSwapService.listSwaps(context, new ShiftSwapQuery(status, page, pageSize)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ShiftSwapResponse> createSwap(@Valid @RequestBody ShiftSwapCreateRequest request) {
        CurrentUser user = currentUserProvider.requireTenantUser();
        SwapActorContext context = context(user, currentUserProvider.requireEmployeeId());
        return ApiResponse.ok(new ShiftSwapResponse(shiftSwapService.createSwap(context, request)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ShiftSwapResponse> decideSwap(
            @PathVariable String id,
            @Valid @RequestBody ShiftSwapDecideRequest request) {
        SwapActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new ShiftSwapResponse(shiftSwapService.decideSwap(context, id, request)));
    }

    private SwapActorContext context(CurrentUser user) {
        return context(user, user.employeeId());
    }

    private static SwapActorContext context(CurrentUser user, String employeeId) {
        return new SwapActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                employeeId,
                user.permissions() == null ? List.of() : user.permissions());
    }
}
