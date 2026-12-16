package com.workzenhr.modules.assets.application;

/**
 * Asset register operations — mirrors the TS service entry point
 * {@code asset.service.server.ts}, which re-exports {@code listAssets},
 * {@code createAsset}, {@code patchAsset}, {@code deleteAsset} (crud) and
 * {@code allocateAsset}, {@code returnAsset} (allocation). {@code AssetAssignment}
 * has no routes of its own; it is created/closed only via allocate/return.
 * <p>
 * Every operation is tenant-scoped through {@link AssetActorContext} and
 * audits the mutation (cross-module TODO — see docs/modules/assets.md).
 * Business-rule violations are expected to surface as
 * {@code com.workzenhr.common.BusinessException}.
 */
public interface AssetService {

    /** GET /assets — paginated register with status/category/search filters. */
    AssetListResponse listAssets(AssetActorContext ctx, AssetListQuery query);

    /** POST /assets — register a new asset; serial numbers unique per tenant among live assets. */
    AssetDTO createAsset(AssetActorContext ctx, AssetCreateRequest request);

    /** PATCH /assets/{id} — edit details and/or retire via {@code status = RETIRED}. */
    AssetDTO patchAsset(AssetActorContext ctx, String id, AssetPatchRequest request);

    /** DELETE /assets/{id} — soft delete; blocked while an assignment is active. */
    void deleteAsset(AssetActorContext ctx, String id);

    /** POST /assets/{id}/allocate — hand an AVAILABLE asset to an active employee. */
    AssetDTO allocateAsset(AssetActorContext ctx, String id, AssetAllocateRequest request);

    /** POST /assets/{id}/return — record a return; GOOD re-opens, DAMAGED/LOST retire. */
    AssetDTO returnAsset(AssetActorContext ctx, String id, AssetReturnRequest request);
}
