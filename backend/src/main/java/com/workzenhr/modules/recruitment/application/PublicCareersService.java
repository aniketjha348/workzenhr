package com.workzenhr.modules.recruitment.application;

/**
 * Public (unauthenticated) careers operations — port of {@code services/careers.service.server.ts}
 * (interface only). The implementation must preserve: tenant resolved by slug and only when ACTIVE,
 * the recruitment-feature-disabled case is indistinguishable from an unknown tenant (404 semantics),
 * only OPEN roles are listed/accept applications, lower-cased email + duplicate guard, and the
 * {@code careers_page} source / {@code APPLIED} stage defaults. The tenant for an application comes
 * from the resolved tenant of {@code body.tenant} (equivalently via the job), never from caller input
 * beyond the slug.
 *
 * <p>Cross-module TODOs for the implementation: tenant-by-slug lookup and the platform feature-flag
 * settings (identity/platform modules), plus per-IP rate limiting in the web layer.</p>
 */
public interface PublicCareersService {

    /** GET public careers — open roles of the tenant resolved (case-insensitively) by {@code slug}. */
    PublicCareersResponseDTO listPublicCareers(String slug);

    /** POST public careers apply — creates an APPLIED candidate tagged {@code careers_page}. */
    CareersApplyResponseDTO applyToPublicCareers(CareersApplyRequest body);
}
