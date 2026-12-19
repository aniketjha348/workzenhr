package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetStatus;

/**
 * List filters — mirrors TS {@code AssetListQuery} ({@code AssetListQuerySchema}).
 * All components nullable/optional; {@code q} matches name/serial/make/model.
 * {@code employeeId} narrows to assets currently assigned to that employee
 * (Employee 360°).
 */
public record AssetListQuery(
        AssetStatus status,
        AssetCategory category,
        String q,
        Integer page,
        Integer pageSize,
        String employeeId
) {

    /** Pre-Employee-360 constructor (no employee narrowing). */
    public AssetListQuery(AssetStatus status, AssetCategory category, String q, Integer page, Integer pageSize) {
        this(status, category, q, page, pageSize, null);
    }
}
