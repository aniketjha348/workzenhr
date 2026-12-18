package com.workzenhr.modules.reports.application;

/**
 * Global-search port — mirrors
 * {@code D:\hrms\src\modules\reports\api\search\route.ts}
 * ({@code GET /api/v1/tenant/search?q=}).
 * <p>
 * {@code q} shorter than 2 chars returns all sections empty. Each section stays
 * permission/visibility-gated in the implementation: employees
 * ({@code employees:read}), announcements (ALL + own department), documents
 * ({@code documents:read_all} + documents module entitlement + tier
 * visibility), jobs ({@code recruitment:read} + recruitment module entitlement
 * + feature switch). Tenant resolution comes from the security context only.
 */
public interface GlobalSearchService {

    GlobalSearchResultDto search(String q);
}
