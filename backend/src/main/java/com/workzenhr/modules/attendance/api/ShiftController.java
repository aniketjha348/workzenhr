package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.DeleteResponse;
import com.workzenhr.modules.attendance.application.ShiftActorContext;
import com.workzenhr.modules.attendance.application.ShiftAssignRequest;
import com.workzenhr.modules.attendance.application.ShiftAssignResponse;
import com.workzenhr.modules.attendance.application.ShiftCreateRequest;
import com.workzenhr.modules.attendance.application.ShiftListResponse;
import com.workzenhr.modules.attendance.application.ShiftPatchRequest;
import com.workzenhr.modules.attendance.application.ShiftResponse;
import com.workzenhr.modules.attendance.application.ShiftService;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/attendance/shifts (TS: api/attendance/shifts/route.ts,
 * shifts/[id]/route.ts, shifts/assign/route.ts — create returns 201).
 *
 * <p>Actor identity comes from the authenticated session (master prompt
 * §5.1/§8). Creating, editing, deleting and assigning shifts requires
 * {@code attendance:manage_shifts}; listing is available to signed-in users.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/shifts")
public class ShiftController {

    private static final String MANAGE = "attendance:manage_shifts";

    private final ShiftService shiftService;
    private final CurrentUserProvider currentUserProvider;

    public ShiftController(ShiftService shiftService, CurrentUserProvider currentUserProvider) {
        this.shiftService = shiftService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<ShiftListResponse> listShifts() {
        return ApiResponse.ok(shiftService.listShifts(context(currentUserProvider.requireTenantUser())));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ShiftResponse> createShift(@Valid @RequestBody ShiftCreateRequest request) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new ShiftResponse(shiftService.createShift(context, request)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ShiftResponse> patchShift(
            @PathVariable String id,
            @Valid @RequestBody ShiftPatchRequest request) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new ShiftResponse(shiftService.patchShift(context, id, request)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteShift(@PathVariable String id) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new DeleteResponse(shiftService.deleteShift(context, id)));
    }

    @PostMapping("/assign")
    public ApiResponse<ShiftAssignResponse> assignShift(@Valid @RequestBody ShiftAssignRequest request) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new ShiftAssignResponse(shiftService.assignShift(context, request)));
    }

    private static ShiftActorContext context(CurrentUser user) {
        return new ShiftActorContext(user.tenantId(), user.email(), user.role(), user.permissions());
    }
}
