package com.workzenhr.modules.assets.application;

/**
 * Actor/tenant context passed to every service operation — mirrors
 * {@code AssetActorContext} in the TS {@code asset-dto.server.ts}.
 */
public record AssetActorContext(
        String tenantId,
        String actorEmail,
        String actorRole
) {
}
