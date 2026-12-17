package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.PunchActorContext;
import com.workzenhr.modules.attendance.application.PunchGeo;
import com.workzenhr.modules.attendance.application.PunchResponse;
import com.workzenhr.modules.attendance.application.PunchService;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/v1/tenant/attendance/check-in|check-out (TS:
 * api/attendance/check-in/route.ts, check-out/route.ts — check-in returns 201).
 *
 * <p>The punched employee is the session's linked employee profile
 * ({@code requireEmployeeId()}), so a caller can no longer punch on behalf of
 * someone else by sending {@code X-Employee-Id}. The tenant comes from the
 * session as well.
 *
 * <p>Tenant timezone: the session payload carries no zone, so the controller
 * reads the tenant row through the foundation {@link TenantProfilePort} and
 * passes its IANA zone in the punch context. That makes the recorded
 * {@code attendance_record.date} the employee's local day even on a host
 * running in UTC; when the profile is missing or blank the service falls back
 * to the assigned shift's zone and then the injected {@link java.time.Clock}.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance")
public class PunchController {

    private final PunchService punchService;
    private final CurrentUserProvider currentUserProvider;
    private final TenantProfilePort tenantProfilePort;

    public PunchController(PunchService punchService, CurrentUserProvider currentUserProvider,
                           TenantProfilePort tenantProfilePort) {
        this.punchService = punchService;
        this.currentUserProvider = currentUserProvider;
        this.tenantProfilePort = tenantProfilePort;
    }

    /** Optional browser-reported location; omitted body keeps the punch location-less. */
    public record PunchGeoRequest(Double latitude, Double longitude, Double accuracyMeters) {
    }

    @PostMapping("/check-in")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PunchResponse> checkIn(@RequestBody(required = false) PunchGeoRequest body) {
        return ApiResponse.ok(new PunchResponse(punchService.checkIn(context(), geoOf(body))));
    }

    @PostMapping("/check-out")
    public ApiResponse<PunchResponse> checkOut(@RequestBody(required = false) PunchGeoRequest body) {
        return ApiResponse.ok(new PunchResponse(punchService.checkOut(context(), geoOf(body))));
    }

    private static PunchGeo geoOf(PunchGeoRequest body) {
        if (body == null) {
            return null;
        }
        return PunchGeo.of(body.latitude(), body.longitude(), body.accuracyMeters());
    }

    private PunchActorContext context() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return new PunchActorContext(
                user.tenantId(), currentUserProvider.requireEmployeeId(), tenantTimezone(user.tenantId()));
    }

    /** Tenant IANA zone from the persisted tenant row; null (documented fallback) when absent. */
    private String tenantTimezone(String tenantId) {
        if (tenantId == null) {
            return null;
        }
        TenantProfile profile = tenantProfilePort == null ? null : tenantProfilePort.findById(tenantId).orElse(null);
        String zone = profile == null ? null : profile.timezone();
        return zone == null || zone.isBlank() ? null : zone;
    }
}
