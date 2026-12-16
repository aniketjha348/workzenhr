package com.workzenhr.modules.assets.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Allocate payload — mirrors TS {@code AssetAllocateInput} ({@code AssetAllocateSchema}). */
public record AssetAllocateRequest(
        @NotBlank @Size(max = 64) String employeeId,
        @Size(max = 300) String note
) {
}
