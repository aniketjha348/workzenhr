package com.workzenhr.modules.settings.application;

/**
 * Mirrors TS {@code StatutoryProfilePatchSchema}: every field is
 * {@code nullable().optional()} — absent means "leave unchanged", explicit
 * null clears the column. (JSON null vs absent is indistinguishable in a
 * plain record; the implementation-phase binder must preserve presence —
 * see Risks in {@code docs/modules/settings.md}.) Zod constraints to enforce
 * in the service: PAN/TAN regexes (upper-cased), 6-digit pincode, e-mail
 * format, per-field max lengths from {@code settings.schema.ts}.
 */
public record StatutoryProfilePatchRequest(
        String legalName,
        String pan,
        String tan,
        String addressLine,
        String city,
        String state,
        String pincode,
        String phone,
        String email,
        String deductorCategory,
        String responsiblePersonName,
        String responsiblePersonDesignation,
        String responsiblePersonPhone,
        String pfEstablishmentCode,
        String esiEmployerCode,
        String ptRegistrationNumber) {
}
