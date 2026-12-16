package com.workzenhr.modules.billing.application;

import java.util.List;
import java.util.Optional;

/**
 * Module catalog — port of {@code services/module-catalog.ts}
 * ({@code MODULE_CATALOG}, {@code getModule}, always-on/legacy sets,
 * {@code validateModuleKeys}, {@code parsePlanModules},
 * {@code gatedModuleFromPath}, {@code resolveEntitledModules}).
 * The catalog itself is code (21 keys, categories Overview/People/Time/
 * Finance/Talent/Workplace/Insights/Configure); which modules a plan
 * includes is data ({@code Plan.modules}).
 */
public interface ModuleCatalogService {

    List<ModuleDefinitionDTO> listModules();

    Optional<ModuleDefinitionDTO> getModule(String key);

    /** Modules never gated by plan (no feature flag). */
    List<String> alwaysOnModules();

    /** Modules that already had a plan gate (feature-flagged keys only). */
    List<String> legacyFeatureModules();

    List<String> legacyFeatureModulesForPlan(String planKey);

    List<String> modulesForPlanKey(String planKey);

    ValidateModuleKeysResultDTO validateModuleKeys(List<String> keys);

    ParsePlanModulesResultDTO parsePlanModules(String value);

    /** Plan-gated module for a request path, or empty when not gated. */
    Optional<String> gatedModuleFromPath(String pathname);

    /**
     * Entitled modules with grandfathering: latest snapshot wins when
     * initialized, else the plan's stored modules, else the legacy mapping;
     * always-on modules are unioned in at every level.
     */
    List<String> resolveEntitledModules(String snapshotModules, String planModules, String planKey);
}
