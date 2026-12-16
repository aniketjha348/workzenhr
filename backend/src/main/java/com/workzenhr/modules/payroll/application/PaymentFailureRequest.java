package com.workzenhr.modules.payroll.application;

public record PaymentFailureRequest(String employeeId, String reason) {
}
