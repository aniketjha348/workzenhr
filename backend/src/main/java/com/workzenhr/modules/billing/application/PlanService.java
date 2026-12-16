package com.workzenhr.modules.billing.application;

/**
 * Plan catalog operations — port of {@code services/plan.service.server.ts}
 * ({@code listPlans}, {@code listPublicPlans}, {@code createPlan},
 * {@code patchPlan}).
 *
 * <p>TS signatures take a {@code PlatformActorContext} (actor id/email/ip)
 * for the platform audit trail and role gates live in the TS route layer.
 * Those are deliberately NOT parameters here: billing must not import the
 * auth/platformadmin foundation. The impl layer must obtain the actor from
 * the platform-admin foundation contract (see MODULE.md TODOs) before
 * writing {@code plan.created}/{@code plan.updated} audits.
 *
 * <p>Business rules the impl must keep: key uniqueness (409-equivalent),
 * canonical paise + legacy rupee fields written together, plan version
 * bumped ONLY on effective pricing/modules change (atomic increment).
 */
public interface PlanService {

    PlanListResponseDTO listPlans();

    PublicPlanListResponseDTO listPublicPlans();

    PlanDTO createPlan(PlanCreateRequest request);

    PlanDTO patchPlan(String id, PlanPatchRequest request);
}
