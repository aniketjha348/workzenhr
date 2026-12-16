package com.workzenhr.modules.auth.application;

/**
 * Public workspace branding for the tenant login screen — mirrors the TS
 * {@code resolveWorkspace} result. Explicit non-sensitive shape only: the
 * workspace status is never exposed pre-auth.
 */
public record WorkspaceResponse(
        String name,
        String logoText,
        String brandColor
) {
}
