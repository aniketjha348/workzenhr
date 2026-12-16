package com.workzenhr.modules.employees.application;

/** Employee certification row (V15 profile section). Dates are YYYY-MM-DD or null. */
public record CertificationDTO(
        String id,
        String employeeId,
        String name,
        String issuer,
        String issuedDate,
        String expiryDate) {
}
