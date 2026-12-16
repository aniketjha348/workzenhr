package com.workzenhr.modules.recruitment.application;

/**
 * Result of {@code POST /api/v1/public/careers/apply}. Success: {@code ok=true} plus
 * {@code applicationId}; honeypot drop: {@code ok=true} only; throttled: {@code ok=true,
 * throttled=true} (rate limiting is a cross-cutting TODO — see docs).
 */
public record CareersApplyResponseDTO(boolean ok, String applicationId, Boolean throttled) {}
