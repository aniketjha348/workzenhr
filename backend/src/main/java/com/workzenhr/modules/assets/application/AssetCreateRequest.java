package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetCategory;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Create payload — mirrors TS {@code AssetCreateInput} ({@code AssetCreateSchema}).
 * Only {@code name} is required; {@code purchaseDate} is a {@code YYYY-MM-DD} string.
 */
public record AssetCreateRequest(
        @NotBlank @Size(max = 120) String name,
        AssetCategory category,
        @Size(max = 80) String serialNumber,
        @Size(max = 60) String make,
        @Size(max = 60) String model,
        String purchaseDate,
        @Digits(integer = 12, fraction = 2) BigDecimal value,
        @Size(max = 300) String notes
) {
}
