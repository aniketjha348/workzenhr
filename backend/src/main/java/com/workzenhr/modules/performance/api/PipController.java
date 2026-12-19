package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.PipCreateRequestDTO;
import com.workzenhr.modules.performance.application.PipDTO;
import com.workzenhr.modules.performance.application.PipPatchRequestDTO;
import com.workzenhr.modules.performance.application.PipService;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * PIP tracker API (issue #113): list, create and update performance
 * improvement plans. Visibility and outcome-state rules live in
 * {@link PipService}.
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/pips")
@Validated
public class PipController {

    private final PipService pipService;
    private final CurrentUserProvider currentUserProvider;

    public PipController(PipService pipService, CurrentUserProvider currentUserProvider) {
        this.pipService = pipService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<PipDTO>> listPips() {
        return ApiResponse.ok(pipService.listPips(actorContext()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PipDTO> createPip(@Valid @RequestBody PipCreateRequestDTO body) {
        return ApiResponse.ok(pipService.createPip(actorContext(), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PipDTO> patchPip(@PathVariable String id,
                                        @Valid @RequestBody PipPatchRequestDTO body) {
        return ApiResponse.ok(pipService.patchPip(actorContext(), id, body));
    }

    private ReviewActorContext actorContext() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return new ReviewActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
    }
}
