package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.recruitment.application.CareersApplyRequest;
import com.workzenhr.modules.recruitment.application.CareersApplyResponseDTO;
import com.workzenhr.modules.recruitment.application.PublicCareersResponseDTO;
import com.workzenhr.modules.recruitment.application.PublicCareersService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/public/careers} — unauthenticated port of {@code api/careers/route.ts} and
 * {@code api/careers/apply/route.ts}. The tenant is resolved from the {@code tenant} slug (never
 * from an auth session); only OPEN roles of an ACTIVE tenant are published/accept applications.
 *
 * <p>TODO(web-layer integration): the TS per-IP rate limits (list 60/min, apply 5/hour, with the
 * apply-throttled silent {@code {ok:true, throttled:true}} response) need a shared rate-limit
 * filter/interceptor (Redis-backed) outside this module. The honeypot drop is kept here exactly
 * as in TS: a non-empty {@code website} silently returns {@code {ok:true}} and creates nothing.</p>
 */
@RestController
@RequestMapping("/api/v1/public/careers")
public class PublicCareersController {

    private final PublicCareersService careersService;

    public PublicCareersController(PublicCareersService careersService) {
        this.careersService = careersService;
    }

    /** GET ?tenant=&lt;slug&gt; — open roles for the tenant resolved by slug (case-insensitive). */
    @GetMapping
    public ApiResponse<PublicCareersResponseDTO> listPublicCareers(@RequestParam String tenant) {
        return ApiResponse.ok(careersService.listPublicCareers(tenant.toLowerCase()));
    }

    /** POST /apply — account-free application; honeypot submissions are silently accepted and dropped. */
    @PostMapping("/apply")
    public ApiResponse<CareersApplyResponseDTO> applyToPublicCareers(
            @Valid @RequestBody CareersApplyRequest body) {
        if (body.website() != null && !body.website().trim().isEmpty()) {
            return ApiResponse.ok(new CareersApplyResponseDTO(true, null, null));
        }
        return ApiResponse.ok(careersService.applyToPublicCareers(body));
    }
}
