package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Patch for an FBP plan. A {@code null} field leaves the stored value
 * untouched; a non-null {@code components} list replaces the plan heads
 * wholesale (the salary-template precedent) — an empty list clears them.
 */
public record FbpPlanPatchRequest(String name, String description, Boolean isActive, List<FbpPlanComponentRequest> components) {
}
