package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.AutoCheckoutService;
import com.workzenhr.modules.attendance.application.PunchResponse;
import com.workzenhr.modules.attendance.application.ShiftActorContext;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/v1/tenant/attendance/records/{id}/auto-checkout (V13 admin
 * recompute): closes one record on a closed day according to the applicable
 * shift's auto check-out mode. Gated on {@code attendance:manage_shifts} like
 * the other shift-management endpoints; tenant/actor come from the session.
 * The response reuses the punch payload shape.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/records")
public class AutoCheckoutController {

    private static final String MANAGE = "attendance:manage_shifts";

    private final AutoCheckoutService autoCheckoutService;
    private final CurrentUserProvider currentUserProvider;

    public AutoCheckoutController(AutoCheckoutService autoCheckoutService,
                                  CurrentUserProvider currentUserProvider) {
        this.autoCheckoutService = autoCheckoutService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/{id}/auto-checkout")
    public ApiResponse<PunchResponse> applyAutoCheckout(@PathVariable String id) {
        ShiftActorContext context = context(currentUserProvider.requireTenantUser(MANAGE));
        return ApiResponse.ok(new PunchResponse(autoCheckoutService.applyAutoCheckout(context, id)));
    }

    private static ShiftActorContext context(CurrentUser user) {
        return new ShiftActorContext(user.tenantId(), user.email(), user.role());
    }
}
