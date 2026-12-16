package com.workzenhr.modules.payroll.application;

/**
 * Portal-session exchange payload (Wave U3): the raw contractor portal
 * token (minted by HR via {@code POST /contractors/{id}/portal-token}).
 * The public controller accepts the token here OR in the
 * {@code X-Contractor-Token} header (the header wins when both are
 * present non-blank, matching the token self-view's transport); the
 * exchange itself never returns payslip data — only session creation.
 * A missing/blank token in both places answers the generic 403.
 */
public record ContractorSessionExchangeRequest(
        String token) {
}
