package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * HR review of one PENDING FBP proof (slice T1). On approve,
 * {@code approvedAmount} may be null (= approve the full claimed amount); a
 * supplied amount must be &gt; 0 and &lt;= the claimed amount. On reject the
 * approved amount is disregarded and stored as null. {@code reviewNote} is
 * optional on approve and stored verbatim (trimmed) when supplied.
 */
public record FbpProofReviewRequest(BigDecimal approvedAmount, String reviewNote) {
}
