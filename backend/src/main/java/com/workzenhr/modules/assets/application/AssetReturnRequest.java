package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetReturnCondition;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Return payload — mirrors TS {@code AssetReturnInput} ({@code AssetReturnSchema}). */
public record AssetReturnRequest(
        @NotNull AssetReturnCondition condition,
        @Size(max = 300) String note
) {
}
