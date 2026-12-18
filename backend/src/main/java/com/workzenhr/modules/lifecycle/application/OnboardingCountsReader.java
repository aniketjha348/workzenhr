package com.workzenhr.modules.lifecycle.application;

/**
 * Tenant-setup counts for the OWNER onboarding checklist: the checklist is
 * computed from cross-module row counts (departments, employees, leave types,
 * payroll rules, office locations, shifts, holidays, salary structures) plus
 * the tenant profile fields. The lifecycle module must not import the owning
 * business modules (ArchUnit), so the read path is a tenant-scoped SQL
 * projection in this module's infrastructure (same precedent as
 * reports/leave holiday readers).
 */
public interface OnboardingCountsReader {

    /** Live (non-deleted) setup counts for one tenant. */
    record SetupCounts(long departments, long employees, long leaveTypes,
                       long payrollRules, long officeLocations,
                       long shifts, long holidays, long salaryStructures) {
    }

    /** Counts for the tenant; every count is a real row count (0 when the tenant has none). */
    SetupCounts counts(String tenantId);
}
