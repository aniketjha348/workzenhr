package com.workzenhr.modules.marketing.application;

/**
 * Public plans catalog consumed by the marketing site.
 * Source (TS): {@code billing/services/plan.service.server.ts#listPublicPlans}
 * behind {@code billing/api/public-plans/route.ts}.
 *
 * <p>Ownership note: the Plan model and its pricing logic are billing-owned —
 * marketing deliberately has no JPA entity or repository for it (see
 * docs/modules/marketing.md). The future implementation must delegate to the
 * billing-owned active-plans listing.
 */
public interface PublicPlansService {

    /** Lists active plans with canonical (paise) pricing fields. */
    PublicPlansResponse listPublicPlans();
}
