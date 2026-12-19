package com.workzenhr.modules.assets.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.assets.application.AssetActorContext;
import com.workzenhr.modules.assets.application.AssetAllocateRequest;
import com.workzenhr.modules.assets.application.AssetCreateRequest;
import com.workzenhr.modules.assets.application.AssetDTO;
import com.workzenhr.modules.assets.application.AssetDeleteResponse;
import com.workzenhr.modules.assets.application.AssetListQuery;
import com.workzenhr.modules.assets.application.AssetListResponse;
import com.workzenhr.modules.assets.application.AssetPatchRequest;
import com.workzenhr.modules.assets.application.AssetReturnRequest;
import com.workzenhr.modules.assets.application.AssetService;
import com.workzenhr.modules.assets.application.SingleAssetResponse;
import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetStatus;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Asset register endpoints. Tenant, actor email and actor role come from the
 * authenticated session (master prompt §5.1/§8) — no identity headers.
 *
 * <p>Reads require {@code assets:read}; registration, edits, retirement,
 * allocation and return require {@code assets:manage}.
 */
@RestController
@RequestMapping("/api/v1/tenant/assets")
public class AssetController {

    private static final String READ = "assets:read";
    private static final String MANAGE = "assets:manage";

    private final AssetService assetService;
    private final CurrentUserProvider currentUserProvider;

    public AssetController(AssetService assetService, CurrentUserProvider currentUserProvider) {
        this.assetService = assetService;
        this.currentUserProvider = currentUserProvider;
    }

    private static AssetActorContext actorContext(CurrentUser user) {
        return new AssetActorContext(user.tenantId(), user.email(), user.role());
    }

    /** GET /api/v1/tenant/assets — paginated register (TS: assets/route.ts GET). */
    @GetMapping
    public ApiResponse<AssetListResponse> listAssets(
            @RequestParam(required = false) AssetStatus status,
            @RequestParam(required = false) AssetCategory category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String employeeId) {
        CurrentUser actor = currentUserProvider.requireTenantUser(READ);
        AssetListQuery query = new AssetListQuery(status, category, q, page, pageSize, employeeId);
        return ApiResponse.ok(assetService.listAssets(actorContext(actor), query));
    }

    /** POST /api/v1/tenant/assets — register a new asset (TS: assets/route.ts POST). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SingleAssetResponse> createAsset(@Valid @RequestBody AssetCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(new SingleAssetResponse(assetService.createAsset(actorContext(actor), request)));
    }

    /** PATCH /api/v1/tenant/assets/{id} — edit details and/or retire (TS: assets/[id]/route.ts PATCH). */
    @PatchMapping("/{id}")
    public ApiResponse<SingleAssetResponse> patchAsset(
            @PathVariable String id,
            @Valid @RequestBody AssetPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(new SingleAssetResponse(
                assetService.patchAsset(actorContext(actor), id, request)));
    }

    /** DELETE /api/v1/tenant/assets/{id} — soft delete (TS: assets/[id]/route.ts DELETE). */
    @DeleteMapping("/{id}")
    public ApiResponse<AssetDeleteResponse> deleteAsset(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        assetService.deleteAsset(actorContext(actor), id);
        return ApiResponse.ok(new AssetDeleteResponse(true));
    }

    /** POST /api/v1/tenant/assets/{id}/allocate — assign to an employee (TS: assets/[id]/allocate/route.ts POST). */
    @PostMapping("/{id}/allocate")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SingleAssetResponse> allocateAsset(
            @PathVariable String id,
            @Valid @RequestBody AssetAllocateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(new SingleAssetResponse(
                assetService.allocateAsset(actorContext(actor), id, request)));
    }

    /** POST /api/v1/tenant/assets/{id}/return — record a return (TS: assets/[id]/return/route.ts POST). */
    @PostMapping("/{id}/return")
    public ApiResponse<SingleAssetResponse> returnAsset(
            @PathVariable String id,
            @Valid @RequestBody AssetReturnRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser(MANAGE);
        return ApiResponse.ok(new SingleAssetResponse(
                assetService.returnAsset(actorContext(actor), id, request)));
    }
}
