package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.CreateSurveyRequest;
import com.workzenhr.modules.communications.application.DeleteResponse;
import com.workzenhr.modules.communications.application.PatchSurveyRequest;
import com.workzenhr.modules.communications.application.SubmitSurveyResponseRequest;
import com.workzenhr.modules.communications.application.SurveyActorContext;
import com.workzenhr.modules.communications.application.SurveyDetailResponse;
import com.workzenhr.modules.communications.application.SurveyListResponse;
import com.workzenhr.modules.communications.application.SurveyResultsResponse;
import com.workzenhr.modules.communications.application.SurveyService;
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
 * Survey / eNPS surface (issue #117). Any member with {@code surveys:respond}
 * sees surveys and submits one response; {@code surveys:manage} holders
 * create, close/reopen, delete and read thresholded results.
 */
@RestController
@RequestMapping("/api/v1/tenant/surveys")
public class SurveyController {

    private final SurveyService surveyService;
    private final CurrentUserProvider currentUserProvider;

    public SurveyController(SurveyService surveyService, CurrentUserProvider currentUserProvider) {
        this.surveyService = surveyService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/surveys. */
    @GetMapping
    public ApiResponse<SurveyListResponse> listSurveys() {
        currentUserProvider.requireTenantUser("surveys:respond");
        return ApiResponse.ok(surveyService.listSurveys(context()));
    }

    /** POST /api/v1/tenant/surveys - returns 201. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SurveyDetailResponse> createSurvey(
            @Valid @RequestBody CreateSurveyRequest request) {
        currentUserProvider.requireTenantUser("surveys:manage");
        return ApiResponse.ok(surveyService.createSurvey(context(), request));
    }

    /** GET /api/v1/tenant/surveys/{id}. */
    @GetMapping("/{id}")
    public ApiResponse<SurveyDetailResponse> getSurvey(@PathVariable String id) {
        currentUserProvider.requireTenantUser("surveys:respond");
        return ApiResponse.ok(surveyService.getSurvey(context(), id));
    }

    /** GET /api/v1/tenant/surveys/{id}/results - thresholded aggregates. */
    @GetMapping("/{id}/results")
    public ApiResponse<SurveyResultsResponse> results(@PathVariable String id) {
        currentUserProvider.requireTenantUser("surveys:manage");
        return ApiResponse.ok(surveyService.results(context(), id));
    }

    /** POST /api/v1/tenant/surveys/{id}/responses - the caller's one response. */
    @PostMapping("/{id}/responses")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SurveyDetailResponse> submitResponse(
            @PathVariable String id,
            @Valid @RequestBody SubmitSurveyResponseRequest request) {
        currentUserProvider.requireTenantUser("surveys:respond");
        return ApiResponse.ok(surveyService.submitResponse(context(), id, request));
    }

    /** PATCH /api/v1/tenant/surveys/{id} - close/reopen. */
    @PatchMapping("/{id}")
    public ApiResponse<SurveyDetailResponse> patchSurvey(
            @PathVariable String id,
            @Valid @RequestBody PatchSurveyRequest request) {
        currentUserProvider.requireTenantUser("surveys:manage");
        return ApiResponse.ok(surveyService.patchSurvey(context(), id, request));
    }

    /** DELETE /api/v1/tenant/surveys/{id} - soft delete. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteSurvey(@PathVariable String id) {
        currentUserProvider.requireTenantUser("surveys:manage");
        return ApiResponse.ok(surveyService.deleteSurvey(context(), id));
    }

    private SurveyActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return new SurveyActorContext(actor.tenantId(), actor.email(), actor.role(), actor.userId(),
                actor.permissions() == null ? java.util.List.of() : actor.permissions());
    }
}
