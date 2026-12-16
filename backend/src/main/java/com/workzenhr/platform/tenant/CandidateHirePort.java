package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Foundation hook: create the {@code Employee} record for a hired candidate.
 *
 * <p>The recruitment module may not import the employees module (ArchUnit:
 * business modules must not depend on each other), so the hire side effect
 * requested by {@code PATCH /candidates/{id}} with {@code createEmployee=true}
 * is expressed here and implemented by the employees module's adapter. This
 * mirrors {@link LeaveDecisionNotificationPort}: the port is deliberately
 * dependency-free (plain primitives, no module types) and the adapter runs in
 * the caller's transaction, so a failed hire rolls the candidate patch back.</p>
 *
 * <p>Calling convention (enforced by the recruitment service): the port is
 * only invoked when the target stage is {@code HIRED} and the stage actually
 * changes. A candidate already in {@code HIRED} can only move to a terminal
 * state, so the stage transition itself is the double-hire guard — there is
 * no candidate→employee linkage column to consult.</p>
 */
public interface CandidateHirePort {

    /**
     * Creates an employee for the hired candidate.
     *
     * @param notice primitive payload of the candidate to hire
     * @return the new employee id, or {@link Optional#empty()} when the
     *         adapter could not create the record (never {@code null})
     */
    Optional<String> hireCandidate(CandidateHireNotice notice);

    /**
     * Primitive payload for a candidate hire.
     *
     * @param tenantId  server-derived tenant of the candidate
     * @param firstName candidate first name (first whitespace token), required
     * @param lastName  remainder after the first token ({@code "-"} when the
     *                  candidate name is a single token), required
     * @param email     candidate email, may be {@code null}
     * @param phone     candidate phone, may be {@code null}
     * @param jobTitle  title of the job the candidate was hired for, may be
     *                  {@code null}; used only for the audit detail text
     */
    record CandidateHireNotice(
            String tenantId,
            String firstName,
            String lastName,
            String email,
            String phone,
            String jobTitle) {
    }
}
