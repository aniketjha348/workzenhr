package com.workzenhr.modules.auth.application;

/**
 * Slug availability result — mirrors the TS slug-check response
 * {@code { available, error? }}. {@code error} is {@code null} when the slug
 * is available.
 */
public record SlugCheckResponse(
        boolean available,
        String error
) {
}
