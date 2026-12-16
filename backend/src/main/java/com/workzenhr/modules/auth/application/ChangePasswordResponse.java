package com.workzenhr.modules.auth.application;

/**
 * Password-change result — mirrors the TS change-password response
 * {@code { changed: true, userType: "tenant" | "platform" }}, naming the
 * domain whose credential was rotated.
 */
public record ChangePasswordResponse(
        boolean changed,
        String userType
) {
}
