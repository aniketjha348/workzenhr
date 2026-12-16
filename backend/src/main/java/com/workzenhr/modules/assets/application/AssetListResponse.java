package com.workzenhr.modules.assets.application;

import java.util.List;

/** Paginated register — mirrors the TS {@code listAssets} return shape. */
public record AssetListResponse(
        List<AssetDTO> rows,
        long total,
        int page,
        int pageSize
) {
}
