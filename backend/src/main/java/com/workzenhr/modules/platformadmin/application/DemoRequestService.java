package com.workzenhr.modules.platformadmin.application;

/**
 * Demo-request intake + triage — interface only (no impl in this port wave).
 * Port of {@code demo-request.service.server.ts}. The public submit path is
 * anti-abuse-guarded in the controller (per-IP rate limit + honeypot, both
 * answered indistinguishably); this service is the domain write only.
 * Retention (anonymise/delete) is a scheduled job, not an HTTP service method.
 */
public interface DemoRequestService {

    void submitDemoRequest(PublicDemoRequestDto input);

    DemoRequestResponseDto updateDemoRequest(
            PlatformActorContextDto actor, String id, DemoRequestPatchDto body, String ip);
}
