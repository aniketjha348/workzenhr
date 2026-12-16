package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * ESS self-service proof submission (slice T1). There is deliberately no
 * employeeId field: the employee is always the signed-in session's linked
 * employee (the tax-declaration / own-allocation pattern), so nobody can
 * file a proof for another employee through this shape.
 * {@code claimedAmount} is a full-month amount on the same basis as the
 * allocation's {@code monthlyAmount}; it must be present and &gt; 0.
 */
public record FbpProofSubmitRequest(String planId, String componentId, BigDecimal claimedAmount,
                                    String financialYear) {
}
