package com.workzenhr.modules.payroll.application;

/**
 * One employee whose payment is deliberately held while the rest of the run
 * is recorded (issue #106). A hold is not a bank failure: the payslip is
 * marked HELD with this reason and stays out of the bank advice until it is
 * released by recording its payment without the hold.
 */
public record PaymentHoldRequest(String employeeId, String reason) {
}
