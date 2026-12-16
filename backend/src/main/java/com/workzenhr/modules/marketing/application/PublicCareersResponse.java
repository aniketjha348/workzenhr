package com.workzenhr.modules.marketing.application;

import java.util.List;

/**
 * Response body of {@code GET /api/v1/public/careers?tenant=<slug>}.
 * Source: {@code recruitment/services/careers.service.server.ts#listPublicCareers}.
 */
public record PublicCareersResponse(
        CareersTenantDto tenant,
        List<CareersJobDto> rows) {
}
