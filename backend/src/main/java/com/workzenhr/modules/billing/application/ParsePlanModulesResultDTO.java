package com.workzenhr.modules.billing.application;

import java.util.List;

/**
 * Port of the {@code parsePlanModules} result in
 * {@code services/module-catalog.ts}: null/malformed -&gt; uninitialized
 * (fallback applies), {@code "[]"} -&gt; initialized with an empty list.
 */
public record ParsePlanModulesResultDTO(boolean initialized, List<String> modules, List<String> invalid) {
}
