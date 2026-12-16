package com.workzenhr.modules.platformadmin.application;

/**
 * Port of {@code DemoRequestPatchSchema} ({@code validators/demo-request.schema.ts}).
 * {@code status}: NEW | CONTACTED | CLOSED. At least one field must be present (TS refine).
 */
public record DemoRequestPatchDto(
        String status,
        Boolean legalHold) {
}
