package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

/**
 * Outcome of recording a bank payment. {@code heldCount/held} report the
 * employees whose payment was deliberately deferred (issue #106); they keep
 * payment status HELD and stay out of the bank advice. The seven-argument
 * constructor preserves the pre-hold wire shape for existing callers.
 */
public record RecordPaymentResponse(String runId, LocalDate date, String reference,
                                    Integer paidCount, Integer failedCount, Integer skippedCount,
                                    List<PaymentFailureRequest> failures,
                                    Integer heldCount, List<PaymentHoldRequest> held) {

    public RecordPaymentResponse(String runId, LocalDate date, String reference,
                                 Integer paidCount, Integer failedCount, Integer skippedCount,
                                 List<PaymentFailureRequest> failures) {
        this(runId, date, reference, paidCount, failedCount, skippedCount, failures, 0, List.of());
    }
}
