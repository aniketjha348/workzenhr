package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.DeleteResponse;
import com.workzenhr.modules.attendance.application.HolidayActorContext;
import com.workzenhr.modules.attendance.application.HolidayCreateRequest;
import com.workzenhr.modules.attendance.application.HolidayListQuery;
import com.workzenhr.modules.attendance.application.HolidayListResponse;
import com.workzenhr.modules.attendance.application.HolidayPatchRequest;
import com.workzenhr.modules.attendance.application.HolidayResponse;
import com.workzenhr.modules.attendance.application.HolidayService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/attendance/holidays (TS: api/attendance/holidays/route.ts,
 * holidays/[id]/route.ts — create returns 201; writes need
 * {@code attendance:manage_holidays}).
 *
 * <p>Actor identity comes from the authenticated session (master prompt
 * §5.1/§8). Creating, editing and deleting holidays requires
 * {@code attendance:manage_holidays}; listing is available to signed-in users.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/holidays")
public class HolidayController {

    private static final String MANAGE = "attendance:manage_holidays";

    private final HolidayService holidayService;
    private final CurrentUserProvider currentUserProvider;

    public HolidayController(HolidayService holidayService, CurrentUserProvider currentUserProvider) {
        this.holidayService = holidayService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<HolidayListResponse> listHolidays(
            @RequestParam(required = false) Integer year) {
        HolidayActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(holidayService.listHolidays(context, new HolidayListQuery(year)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<HolidayResponse> createHoliday(
            @Valid @RequestBody HolidayCreateRequest request) {
        HolidayActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new HolidayResponse(holidayService.createHoliday(context, request)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<HolidayResponse> patchHoliday(
            @PathVariable String id,
            @Valid @RequestBody HolidayPatchRequest request) {
        HolidayActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new HolidayResponse(holidayService.patchHoliday(context, id, request)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteHoliday(@PathVariable String id) {
        HolidayActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new DeleteResponse(holidayService.deleteHoliday(context, id)));
    }

    private static HolidayActorContext context(CurrentUser user) {
        return new HolidayActorContext(user.tenantId(), user.email(), user.role());
    }
}
