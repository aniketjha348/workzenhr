package com.workzenhr.modules.payroll.application;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Optional body for POST /payroll/runs/{id}/approve.
 * {@code negativeNetConsentEmployeeIds} lists the employees with negative net
 * pay the approver explicitly consented to deduct; approval is refused when any
 * negative-net employee on the run is not named here (the existing
 * NEGATIVE_NET blocker). Null/omitted behaves like an empty list, so callers
 * that send no body keep the pre-consent behaviour.
 */
public record PayrollApproveRequest(
        @Size(max = 5000) List<String> negativeNetConsentEmployeeIds) {
}
