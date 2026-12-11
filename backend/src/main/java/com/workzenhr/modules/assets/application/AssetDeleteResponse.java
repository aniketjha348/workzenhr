package com.workzenhr.modules.assets.application;

/** Delete acknowledgement — mirrors the TS route's {@code { ok: true }} payload. */
public record AssetDeleteResponse(
        boolean ok
) {
}
