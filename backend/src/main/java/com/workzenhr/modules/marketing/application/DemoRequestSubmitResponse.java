package com.workzenhr.modules.marketing.application;

/**
 * Response body of {@code POST /api/v1/public/demo-request}.
 * Source: {@code platform-admin/api/public/demo-request/route.ts} returns
 * {@code { ok: true }}, or {@code { ok: true, throttled: true }} when the
 * per-IP rate limit trips (indistinguishable success for bots).
 */
public record DemoRequestSubmitResponse(
        boolean ok,
        Boolean throttled) {
}
