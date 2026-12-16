package com.workzenhr.modules.assets.application;

import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetStatus;

/**
 * List filters — mirrors TS {@code AssetListQuery} ({@code AssetListQuerySchema}).
 * All components nullable/optional; {@code q} matches name/serial/make/model.
 */
public record AssetListQuery(
        AssetStatus status,
        AssetCategory category,
        String q,
        Integer page,
        Integer pageSize
) {
}
