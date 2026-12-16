package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.DemoRequestService;
import com.workzenhr.modules.platformadmin.application.PublicDemoRequestDto;
import com.workzenhr.modules.platformadmin.application.PublicDemoRequestResponseDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of {@code POST /api/v1/public/demo-request} (no auth) — owned end-to-end
 * by platform-admin. Anti-abuse mirrors the TS route: the honeypot is checked
 * here and answered with an indistinguishable success. Per-client-IP throttling
 * is applied upstream by {@code PublicEndpointRateLimitFilter} (POST budget
 * 10/hour per IP+host+path), so this controller does not repeat it.
 */
@RestController
@RequestMapping("/api/v1/public/demo-request")
public class PublicDemoRequestController {

    private final DemoRequestService demoRequestService;

    public PublicDemoRequestController(DemoRequestService demoRequestService) {
        this.demoRequestService = demoRequestService;
    }

    @PostMapping
    public ApiResponse<PublicDemoRequestResponseDto> submitDemoRequest(
            @Valid @RequestBody PublicDemoRequestDto body) {
        // Honeypot tripped — silently accept and drop (TS behaviour).
        if (body.website() != null && !body.website().isBlank()) {
            return ApiResponse.ok(new PublicDemoRequestResponseDto(true, null));
        }
        demoRequestService.submitDemoRequest(body);
        return ApiResponse.ok(new PublicDemoRequestResponseDto(true, null));
    }
}
