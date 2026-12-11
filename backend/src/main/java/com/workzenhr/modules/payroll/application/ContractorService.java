package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Contractor master + payslip generation (Wave R4 foundation; Wave S2 adds
 * per-run generation idempotency, tenant payslip reads and the portal-token
 * self-view). Permission gates live in the controller
 * ({@code payroll:read_all} reads, {@code payroll:process}
 * writes/generate/mint); tenant + actor are always session-derived there and
 * passed in here — never client-supplied. The portal self-view is the one
 * exception: it takes the raw portal token instead of a session tenant.
 */
public interface ContractorService {

    /** {@code status} null/blank lists ACTIVE contractors (the operational default). */
    List<ContractorResponse> listContractorsForActor(String tenantId, String status);

    ContractorResponse getContractorForActor(String tenantId, String contractorId);

    ContractorResponse createContractorForActor(String tenantId, String actorEmail, ContractorCreateRequest request);

    ContractorResponse updateContractorForActor(String tenantId, String actorEmail, String contractorId,
                                                 ContractorPatchRequest request);

    /** ACTIVE → ENDED + contract end date; ending an ENDED contractor conflicts (409). */
    ContractorResponse endContractForActor(String tenantId, String actorEmail, String contractorId,
                                           ContractorEndRequest request);

    /**
     * Generates one contractor payslip per eligible ACTIVE contractor for the
     * run, skipping contractors who already have a payslip for THAT RUN
     * (per-run idempotency since Wave S2/V25 — a second run for the same
     * period, e.g. OFF_CYCLE/BONUS/FINAL_SETTLEMENT, still generates).
     * Generation is run-type agnostic and refuses only PAID/LOCKED/REVERSED/
     * CANCELLED runs, so a FINAL_SETTLEMENT run still in DRAFT is allowed.
     * See {@code ContractorServiceImpl} for the exact computeRun integration
     * hook this method is designed for.
     */
    ContractorGenerationSummaryResponse generatePayslipsForRun(String tenantId, String actorEmail, String runId);

    /**
     * Deletes one run's generated contractor payslips (recalculate/reverse
     * hooks for the integrator-wired computeRun path, Wave BL): generation
     * re-derives them exactly once afterwards.
     */
    void deletePayslipsForRun(String tenantId, String runId);

    /**
     * Tenant payslip read for one contractor, newest period first
     * (Wave S2). Unknown/foreign contractor → 404. {@code year}/{@code month}
     * optionally filter to one period and must be supplied together.
     */
    List<ContractorPayslipResponse> listPayslipsForContractorForActor(
            String tenantId, String contractorId, Integer year, Integer month);

    /**
     * Tenant payslip read for one run (Wave S2): every contractor payslip
     * attached to the run. Unknown/foreign run → 404.
     */
    List<ContractorPayslipResponse> listPayslipsForRunForActor(String tenantId, String runId);

    /**
     * Mints (or rotates) the contractor's portal token (Wave S2; expiry
     * since V30): returns the raw token exactly once and stores only its
     * SHA-256 hash, with expiry now + 90 days
     * ({@code ContractorPortalTokens.PORTAL_TOKEN_TTL_DAYS}). Re-minting
     * burns the previous token immediately, resets the expiry and
     * (Wave U3) revokes the contractor's outstanding portal sessions.
     * Unknown/foreign contractor → 404.
     */
    ContractorPortalTokenResponse mintPortalTokenForActor(String tenantId, String actorEmail, String contractorId);

    /**
     * Public portal self-view (Wave S2): lists the token owner's own payslips,
     * newest period first, optionally filtered by {@code year}/{@code month}
     * (supplied together). Missing/wrong/burned/EXPIRED token → the same
     * generic 403, revealing nothing about which case fired. Tokens minted
     * before V30 carry a NULL expiry and never expire until rotated.
     */
    List<ContractorPayslipResponse> listOwnPayslipsByPortalToken(String rawToken, Integer year, Integer month);

    /**
     * Exchanges a valid portal token for a short-lived portal session
     * (Wave U3/V32): resolves the token under the exact token-view rules
     * above (hash lookup, expiry incl. legacy NULL, same generic 403)
     * and creates a session expiring at now + 12h
     * ({@code ContractorPortalTokens.SESSION_TTL_HOURS}), returning the
     * raw session token exactly once (only its SHA-256 hash is stored).
     * The portal token is NOT burned or rotated by the exchange — the
     * token self-view keeps working afterwards — and the exchange never
     * returns payslip data. Multiple concurrent sessions are allowed.
     */
    ContractorSessionExchangeResponse exchangePortalSession(String rawPortalToken);

    /**
     * Sets (or changes) a contractor's portal password (Wave W3/V35):
     * HR-only ({@code payroll:process} at the controller), strengths
     * checked with the documented v1 local rule (≥ 8 chars, a letter
     * and a digit — the employees module's package-private rule cannot
     * be reused across the module boundary), then BCrypt-hashed via
     * the foundation auth {@code PasswordHasher} and stored with the
     * set instant. The response carries only the contractor id + set
     * instant — never the raw password or the hash. Independent
     * credential: setting the password neither burns/rotates the
     * portal token nor revokes outstanding sessions, and rotating the
     * portal token never clears the password. Unknown/foreign
     * contractor → 404; weak password → 400.
     */
    ContractorPortalPasswordResponse setPortalPasswordForActor(
            String tenantId, String actorEmail, String contractorId, ContractorPortalPasswordRequest request);

    /**
     * Exchanges a contractor code + portal password for a portal
     * session (Wave W3/V35): the same V32 session creation as the
     * portal-token exchange (fixed 12h expiry, raw token returned
     * exactly once, no payslip data). {@code tenantId} is the
     * SERVER-resolved host tenant (bound from the request host by
     * {@code TenantResolutionFilter}), never body-supplied — a code
     * colliding across tenants resolves within this tenant only. A
     * null/blank tenant (unresolvable or inactive host), unknown code,
     * unset password, or wrong password ALL answer the identical
     * generic 403 as portal-session failures, with a dummy BCrypt
     * verification on the unknown/unset paths so timing does not
     * oracle which fired. ENDED contractors may log in (parity with
     * the token self-view, which never excluded ENDED) to view
     * historical payslips. Throttling is the public-endpoint rate
     * limiter on the controller path.
     */
    ContractorSessionExchangeResponse exchangePortalSessionByPassword(
            String tenantId, String contractorCode, String password);

    /**
     * Session-authenticated portal self-view (Wave U3/V32): lists the
     * session owner's own payslips, newest period first, optionally
     * filtered by {@code year}/{@code month} (supplied together) — the
     * same DTO/filter rules as the token view. The tenant comes from
     * the session row (derived from the contractor at exchange time).
     * Missing/unknown/EXPIRED/revoked session → the same generic 403
     * for every failure mode, revealing nothing about which fired.
     * Touches {@code last_used_at} best-effort; use never extends the
     * fixed 12h expiry.
     */
    List<ContractorPayslipResponse> listOwnPayslipsByPortalSession(
            String rawSessionToken, Integer year, Integer month);

    /**
     * Revokes one portal session (Wave U3/V32): sets {@code revoked_at}
     * on a known live (or merely expired) session. Idempotent for a
     * known session — repeating the call succeeds without overwriting
     * the original {@code revoked_at}. Missing/blank/unknown token →
     * the same generic 403 as the session view.
     */
    ContractorSessionLogoutResponse logoutPortalSession(String rawSessionToken);

    /**
     * Creates a contractor FROM an existing employee (Wave U3/V32,
     * internal People-sync-lite): copies identity/bank/statutory facts
     * from the tenant-scoped live employee via
     * {@code ContractorSourcePort} and applies the caller-supplied
     * commercial terms (pay rate, TDS section, payment method, contract
     * window, EPF/ESI flags). Unknown/foreign/soft-deleted employee →
     * 404. A non-ENDED contractor already linked to the same source
     * employee → 409 (an ENDED predecessor allows a fresh engagement).
     * {@code contractorCode} absent → auto-sequenced {@code CON-<n>}.
     */
    ContractorResponse createContractorFromEmployeeForActor(
            String tenantId, String actorEmail, String employeeId, ContractorFromEmployeeRequest request);
}
