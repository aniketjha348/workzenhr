package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Payroll rule version as returned to clients.
 *
 * <p>`statutorilyAcknowledged` is what payroll approval reads: a period is only
 * "signed off" when the rule version in force for it carries an
 * acknowledgment (V43). `acknowledgedAt` is null for versions the tenant has
 * not reviewed — that is a normal, fully supported state; the config still
 * computes off the tenant values and FY presets.
 */
public record PayrollRuleResponse(
        String id,
        Integer version,
        String name,
        String config,
        LocalDate effectiveFrom,
        Boolean isActive,
        LocalDateTime createdAt,
        boolean statutorilyAcknowledged,
        String acknowledgedByEmail,
        LocalDateTime acknowledgedAt,
        String acknowledgedAuthority,
        String acknowledgedRuleRef) {

    /** Pre-V43 arity (no acknowledgment fields): unacknowledged. */
    public PayrollRuleResponse(String id, Integer version, String name, String config,
                               LocalDate effectiveFrom, Boolean isActive, LocalDateTime createdAt) {
        this(id, version, name, config, effectiveFrom, isActive, createdAt,
                false, null, null, null, null);
    }
}
