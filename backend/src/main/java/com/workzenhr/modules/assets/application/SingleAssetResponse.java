package com.workzenhr.modules.assets.application;

/**
 * Wrapper preserving the TS route wire shape {@code { asset: AssetDTO }},
 * used as {@code data} inside the {@code ApiResponse} envelope.
 */
public record SingleAssetResponse(
        AssetDTO asset
) {
}
