package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Create a manpower requisition (issue #112); it starts PENDING. */
public record RequisitionCreateRequest(
        @NotBlank @Size(min = 2, max = 255) String title,
        @Size(max = 255) String departmentId,
        @Min(1) @Max(500) Integer headcount,
        @Min(0) Integer budgetMax,
        @Size(max = 2000) String notes) {
}
