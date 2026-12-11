package com.workzenhr.modules.marketing.application;

import java.util.List;

/**
 * Response body of {@code GET /api/v1/public/plans}.
 * Source: {@code billing/services/plan.service.server.ts#listPublicPlans}
 * returns {@code { rows: PlanDTO[] }} (active plans only).
 */
public record PublicPlansResponse(
        List<PublicPlanDto> rows) {
}
