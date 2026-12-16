package com.workzenhr.modules.lifecycle.application;

/**
 * Exit-flow configs (V14): CRUD with the single-active-per-exit-type rule.
 * Activating a config deactivates the previously active config of the same
 * type; exits already initiated keep the flow they were seeded from.
 */
public interface ExitFlowConfigService {

    ExitFlowConfigListResponseDto listFlows(LifecycleActorContext ctx);

    ExitFlowConfigResponseDto createFlow(LifecycleActorContext ctx, ExitFlowConfigCreateRequestDto body);

    ExitFlowConfigResponseDto patchFlow(LifecycleActorContext ctx, String id, ExitFlowConfigPatchRequestDto body);

    OkDto deleteFlow(LifecycleActorContext ctx, String id);
}
