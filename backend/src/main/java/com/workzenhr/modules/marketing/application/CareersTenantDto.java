package com.workzenhr.modules.marketing.application;

/**
 * Tenant block of the public careers response.
 * Source: {@code recruitment/services/careers.service.server.ts#listPublicCareers}
 * returns {@code { tenant: { name, slug }, rows: [...] }}.
 * The Tenant entity itself is platform-owned and is not duplicated here.
 */
public record CareersTenantDto(
        String name,
        String slug) {
}
