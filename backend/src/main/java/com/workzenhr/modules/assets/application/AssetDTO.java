package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetStatus;

import java.math.BigDecimal;

/**
 * Asset as returned to the frontend — mirrors TS {@code AssetDTO} in
 * {@code src/modules/assets/types.ts}. {@code purchaseDate} and
 * {@code assignedAt} stay ISO strings, as in TS. The assignment-derived
 * fields ({@code assignedTo*}, {@code assignmentCount}) describe the open
 * assignment and the total assignment history count.
 */
public record AssetDTO(
        String id,
        String name,
        AssetCategory category,
        String serialNumber,
        String make,
        String model,
        String purchaseDate,
        BigDecimal value,
        AssetStatus status,
        String notes,
        String assignedToEmployeeId,
        String assignedToName,
        String assignedAt,
        Long assignmentCount
) {
}
