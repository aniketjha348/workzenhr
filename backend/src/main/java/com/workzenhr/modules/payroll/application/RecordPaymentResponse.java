package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

public record RecordPaymentResponse(String runId, LocalDate date, String reference, Integer paidCount, Integer failedCount, Integer skippedCount, List<PaymentFailureRequest> failures) {
}
