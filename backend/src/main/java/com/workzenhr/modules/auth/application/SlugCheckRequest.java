package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Workspace slug availability probe body — mirrors TS {@code SlugCheckSchema}
 * ({@code validators/auth.schema.ts}).
 */
public record SlugCheckRequest(
        @NotBlank @Size(max = 40) String slug
) {
}
