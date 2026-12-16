package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

public record RecordPaymentRequest(LocalDate date, String reference, List<PaymentFailureRequest> failures) {
}
