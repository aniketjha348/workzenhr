package com.workzenhr.modules.marketing.application;

/**
 * Public careers operations consumed by the marketing site.
 * Source (TS): {@code recruitment/services/careers.service.server.ts}
 * ({@code listPublicCareers}, {@code applyToPublicCareers}) behind
 * {@code recruitment/api/careers/route.ts} and {@code .../careers/apply/route.ts}.
 *
 * <p>Ownership note: the underlying models (Tenant, JobOpening, Candidate) are
 * platform/recruitment-owned — marketing deliberately has no JPA entity or
 * repository for them (see docs/modules/marketing.md). The future
 * implementation must delegate to the recruitment-owned operations and keep
 * the TS anti-abuse behaviour (per-IP rate limit, honeypot drop with
 * indistinguishable success) in the route/implementation layer.
 */
public interface PublicCareersService {

    /**
     * Lists OPEN roles of the ACTIVE tenant resolved by slug.
     * Unknown/non-ACTIVE tenants (and recruitment disabled platform-wide) are
     * indistinguishable to callers in the TS implementation (404).
     */
    PublicCareersResponse listPublicCareers(String tenantSlug);

    /**
     * Account-free application to an OPEN role; creates a Candidate row in the
     * tenant pipeline (source {@code careers_page}, stage {@code APPLIED}) in TS.
     */
    CareersApplyResponse applyToPublicCareers(ApplyToCareersRequest request);
}
