package com.workzenhr.modules.billing.application;

/** Port of {@code ModuleDefinition} in {@code services/module-catalog.ts}. */
public record ModuleDefinitionDTO(
        String key,
        String label,
        String description,
        String category,
        String featureFlag,
        String icon) {
}
