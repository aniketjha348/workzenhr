package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.MailStatusDto;
import com.workzenhr.modules.platformadmin.application.MailStatusService;
import com.workzenhr.modules.platformadmin.application.MailTestEmailRequestDto;
import com.workzenhr.modules.platformadmin.application.MailTestResultDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of the platform mail diagnostics surface:
 * {@code GET /api/v1/platform/mail/status} (SUPPORT+) and
 * {@code POST /api/v1/platform/mail/test-email} (OPERATIONS+).
 */
@RestController
@RequestMapping("/api/v1/platform/mail")
public class PlatformMailController {

    private final MailStatusService mailStatusService;

    public PlatformMailController(MailStatusService mailStatusService) {
        this.mailStatusService = mailStatusService;
    }

    @GetMapping("/status")
    public ApiResponse<MailStatusDto> getMailStatus() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(mailStatusService.status());
    }

    @PostMapping("/test-email")
    public ApiResponse<MailTestResultDto> sendTestEmail(
            HttpServletRequest request,
            @Valid @RequestBody MailTestEmailRequestDto body) {
        return ApiResponse.ok(mailStatusService.sendTest(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS),
                body, PlatformActorResolver.clientIp(request)));
    }
}
