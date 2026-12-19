package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Edit a requisition's request fields, or carry a decision note on
 * approve/reject. Status changes only through the explicit decision
 * endpoints, never by patch.
 */
public record RequisitionPatchRequest(
        @Size(max = 255) String title,
        @Size(max = 255) String departmentId,
        @Min(1) @Max(500) Integer headcount,
        @Min(0) Integer budgetMax,
        @Size(max = 1000) String decisionNote,
        @Size(max = 2000) String notes) {
}
