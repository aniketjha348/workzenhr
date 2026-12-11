package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code services/probation.service.server.ts}.
 * Interface only. Probation has no table: list/confirm operate on the
 * employees module's Employee (employmentStatus PROBATION -&gt; ACTIVE,
 * confirmedAt stamped) — impl needs an employees-module contract.
 */
public interface ProbationService {

    /** GET /lifecycle/probation — employees on probation, soonest-ending first, end dates computed. */
    ProbationListResponseDto listProbation(LifecycleActorContext ctx);

    /** POST /lifecycle/probation — confirm one employee (PROBATION -&gt; ACTIVE). */
    ProbationConfirmResponseDto confirmProbation(LifecycleActorContext ctx, ProbationConfirmRequestDto body);
}
