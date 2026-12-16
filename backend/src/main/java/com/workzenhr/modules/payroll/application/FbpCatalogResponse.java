package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * ESS-scoped Flexible Benefit Plan catalog (Wave U1): the tenant's
 * offerable plans an employee can pick their FIRST allocation under --
 * before any allocation exists there was nothing ESS-scoped to read (the
 * admin plan list needs {@code payroll:read_all}).
 *
 * <p>Only ACTIVE plans carrying at least one head whose salary component
 * is still live appear; deleted-component heads are dropped silently here
 * (unlike the admin write paths, an ESS picker never fails on a stale
 * head -- it simply cannot offer it). {@code category} is exposed raw so
 * the ESS UI can scope FBP proof submission to {@code REIMBURSEMENT}
 * heads (the only exempt/proofable category; F11 follow-up): EARNING
 * heads accept allocations but take no proofs.</p>
 */
public record FbpCatalogResponse(String planId, String planName, List<Head> heads) {

    public FbpCatalogResponse {
        heads = heads == null ? List.of() : List.copyOf(heads);
    }

    /**
     * One offerable plan head. {@code label} is the live salary component's
     * display name, falling back to its component key when unnamed.
     * {@code monthlyLimit} null means the head is uncapped;
     * {@code restrictOverride} true means the employee may take exactly
     * the full limit or nothing.
     */
    public record Head(String componentId, String componentKey, String label, String category,
                       BigDecimal monthlyLimit, Boolean restrictOverride) {
    }
}
