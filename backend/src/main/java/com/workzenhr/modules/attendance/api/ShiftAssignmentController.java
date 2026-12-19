package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.DeleteResponse;
import com.workzenhr.modules.attendance.application.EffectiveShiftAssignmentCreateRequest;
import com.workzenhr.modules.attendance.application.EffectiveShiftAssignmentListResponse;
import com.workzenhr.modules.attendance.application.EffectiveShiftAssignmentQuery;
import com.workzenhr.modules.attendance.application.EffectiveShiftAssignmentResponse;
import com.workzenhr.modules.attendance.application.EmployeeAssignmentContext;
import com.workzenhr.modules.attendance.application.ShiftActorContext;
import com.workzenhr.modules.attendance.application.ShiftAssignmentService;
import com.workzenhr.modules.attendance.application.ShiftResolutionResponse;
import com.workzenhr.modules.attendance.application.ShiftRosterBoardResponse;
import com.workzenhr.modules.attendance.application.ShiftRosterBoardService;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/attendance/shifts/assignments (V13 effective-dated and group
 * assignments). All endpoints require {@code attendance:manage_shifts} (the
 * ShiftController gate); tenant/actor come from the session only. The legacy
 * {@code POST /shifts/assign} (single Employee.shiftId) is unchanged.
 * {@code GET /resolve} previews resolution for an employee context — org
 * dimensions are explicit query params because they are employees-owned facts
 * this module cannot read itself; omitted dimensions skip their tiers.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/shifts/assignments")
public class ShiftAssignmentController {

    private static final String MANAGE = "attendance:manage_shifts";

    private final ShiftAssignmentService shiftAssignmentService;
    private final ShiftRosterBoardService shiftRosterBoardService;
    private final CurrentUserProvider currentUserProvider;

    public ShiftAssignmentController(ShiftAssignmentService shiftAssignmentService,
                                     ShiftRosterBoardService shiftRosterBoardService,
                                     CurrentUserProvider currentUserProvider) {
        this.shiftAssignmentService = shiftAssignmentService;
        this.shiftRosterBoardService = shiftRosterBoardService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EffectiveShiftAssignmentResponse> createAssignment(
            @Valid @RequestBody EffectiveShiftAssignmentCreateRequest request) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new EffectiveShiftAssignmentResponse(
                shiftAssignmentService.createAssignment(context, request)));
    }

    @GetMapping
    public ApiResponse<EffectiveShiftAssignmentListResponse> listAssignments(
            @RequestParam(required = false) ShiftAssignmentSourceType sourceType,
            @RequestParam(required = false) String sourceId,
            @RequestParam(required = false) String shiftId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(shiftAssignmentService.listAssignments(
                context, new EffectiveShiftAssignmentQuery(sourceType, sourceId, shiftId, page, pageSize)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteAssignment(@PathVariable String id) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new DeleteResponse(shiftAssignmentService.deleteAssignment(context, id)));
    }

    @GetMapping("/resolve")
    public ApiResponse<ShiftResolutionResponse> resolveShift(
            @RequestParam String employeeId,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) List<String> teamId,
            @RequestParam(required = false) String locationId,
            @RequestParam(required = false) String designationId,
            @RequestParam(required = false) String legacyShiftId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        EmployeeAssignmentContext employee = new EmployeeAssignmentContext(
                employeeId, departmentId, teamId, locationId, designationId, legacyShiftId);
        return ApiResponse.ok(new ShiftResolutionResponse(
                shiftAssignmentService.resolvePreview(context, employee, date)));
    }

    /**
     * Weekly/monthly roster board: employees × days with resolved shifts plus
     * holiday and weekly-off overlays. Same manage_shifts gate as the rest of
     * this controller; the window defaults to the current week and is capped
     * at 62 days server-side.
     */
    @GetMapping("/roster")
    public ApiResponse<ShiftRosterBoardResponse> rosterBoard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(shiftRosterBoardService.rosterBoard(context, from, to));
    }

    private static ShiftActorContext context(CurrentUser user) {
        return new ShiftActorContext(user.tenantId(), user.email(), user.role());
    }
}
