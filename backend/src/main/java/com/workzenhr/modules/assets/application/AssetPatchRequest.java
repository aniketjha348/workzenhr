package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Partial update payload — mirrors TS {@code AssetPatchInput} ({@code AssetPatchSchema}).
 * Every field is optional; {@code null} means "leave unchanged" (except the
 * nullable text fields, where the TS layer also treats an empty string as
 * clear-to-null — see module docs). {@code status} may only be used to RETIRE.
 */
public record AssetPatchRequest(
        @Size(min = 1, max = 120) String name,
        AssetCategory category,
        @Size(max = 80) String serialNumber,
        @Size(max = 60) String make,
        @Size(max = 60) String model,
        String purchaseDate,
        @Digits(integer = 12, fraction = 2) BigDecimal value,
        @Size(max = 300) String notes,
        AssetStatus status
) {
}
