package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

/**
 * Bank-payment recording for an APPROVED run. {@code failures} are transfers
 * the bank rejected; {@code holds} are payments deliberately deferred (issue
 * #106) -- they are marked HELD, not FAILED, and do not block marking the run
 * paid. The three-argument constructor keeps pre-hold callers source-compatible.
 */
public record RecordPaymentRequest(LocalDate date, String reference,
                                   List<PaymentFailureRequest> failures,
                                   List<PaymentHoldRequest> holds,
                                   List<String> reviewedEmployeeIds) {

    public RecordPaymentRequest(LocalDate date, String reference, List<PaymentFailureRequest> failures) {
        this(date, reference, failures, null, null);
    }

    public RecordPaymentRequest(LocalDate date, String reference, List<PaymentFailureRequest> failures,
                                List<PaymentHoldRequest> holds) {
        this(date, reference, failures, holds, null);
    }
}
