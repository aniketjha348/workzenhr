package com.workzenhr.modules.payroll.application;

/**
 * Tenant statutory sign-off for one payroll rule version.
 *
 * <p>The signer names the capacity they are signing in ({@code authority}) and
 * may cite their own document ({@code reference}) so an auditor can trace the
 * acknowledgment back to a signed letter. The service refuses a blank
 * authority: "who verified this" is the whole point of the record.
 */
public record PayrollRuleAcknowledgeRequest(String authority, String reference) {
}
