package com.workzenhr.modules.marketing.application;

/**
 * Response body of {@code POST /api/v1/public/careers/apply}.
 * Source: {@code recruitment/services/careers.service.server.ts#applyToPublicCareers}
 * returns {@code { ok: true, applicationId }}; the route returns
 * {@code { ok: true, throttled: true }} when the per-IP rate limit trips
 * (indistinguishable success, so {@code applicationId} is then null).
 */
public record CareersApplyResponse(
        boolean ok,
        String applicationId,
        Boolean throttled) {
}
