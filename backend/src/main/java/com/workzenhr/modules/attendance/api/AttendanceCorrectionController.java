package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.AttendanceCorrectionService;
import com.workzenhr.modules.attendance.application.CorrectionActorContext;
import com.workzenhr.modules.attendance.application.CorrectionCreateRequest;
import com.workzenhr.modules.attendance.application.CorrectionListQuery;
import com.workzenhr.modules.attendance.application.CorrectionListResponse;
import com.workzenhr.modules.attendance.application.CorrectionPreviewRequest;
import com.workzenhr.modules.attendance.application.CorrectionPreviewResponse;
import com.workzenhr.modules.attendance.application.CorrectionResponse;
import com.workzenhr.modules.attendance.application.CorrectionReviewRequest;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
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
 * /api/v1/tenant/attendance/corrections (TS: api/attendance/corrections/
 * route.ts, corrections/[id]/route.ts — create returns 201; review needs
 * {@code attendance:approve_corrections}).
 *
 * <p>Actor identity comes from the authenticated session (master prompt
 * §5.1/§8): the caller cannot claim another employee, role, user or permission
 * set through headers. Reviewing someone else's correction requires
 * {@code attendance:approve_corrections}; listing and creating stay available
 * to signed-in users with the service applying self-scoping.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/corrections")
public class AttendanceCorrectionController {

    private static final String APPROVE = "attendance:approve_corrections";

    private final AttendanceCorrectionService attendanceCorrectionService;
    private final CurrentUserProvider currentUserProvider;

    public AttendanceCorrectionController(AttendanceCorrectionService attendanceCorrectionService,
                                          CurrentUserProvider currentUserProvider) {
        this.attendanceCorrectionService = attendanceCorrectionService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<CorrectionListResponse> listCorrections(
            @RequestParam(required = false) CorrectionStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CorrectionActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(attendanceCorrectionService.listCorrections(
                context, new CorrectionListQuery(status, page, pageSize)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CorrectionResponse> createCorrection(
            @Valid @RequestBody CorrectionCreateRequest request) {
        CorrectionActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(
                new CorrectionResponse(attendanceCorrectionService.createCorrection(context, request)));
    }

    @PostMapping("/preview")
    public ApiResponse<CorrectionPreviewResponse> previewCorrection(
            @Valid @RequestBody CorrectionPreviewRequest request) {
        CorrectionActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(attendanceCorrectionService.previewCorrection(context, request));
    }

    @PatchMapping("/{id}")
    public ApiResponse<CorrectionResponse> reviewCorrection(
            @PathVariable String id,
            @Valid @RequestBody CorrectionReviewRequest request) {
        CorrectionActorContext context = context(currentUserProvider.requireTenantUser(APPROVE));
        return ApiResponse.ok(new CorrectionResponse(
                attendanceCorrectionService.reviewCorrection(context, id, request)));
    }

    private static CorrectionActorContext context(CurrentUser user) {
        return new CorrectionActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : user.permissions());
    }
}
