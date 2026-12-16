package com.workzenhr.modules.settings.application;

/**
 * Mirrors TS {@code StatutoryProfileDTO}. In TS this type is homed in the
 * payroll module and re-exported by settings; here it is defined in settings
 * (the module that reads/writes the entity) because cross-module imports are
 * forbidden — moving it to {@code common} is a cross-module TODO. All fields
 * nullable, exactly as the TS DTO.
 */
public record StatutoryProfileDto(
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
