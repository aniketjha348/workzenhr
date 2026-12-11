package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * Contractor profile read shape (Wave R4). Deliberately has NO
 * {@code bankAccountNumber} component: the full account number never leaves
 * the service layer — only the derived {@code bankAccountLast4} + IFSC.
 */
public record ContractorResponse(
        String id,
        String tenantId,
        String contractorCode,
        String name,
        String email,
        String phone,
        String pan,
        String bankAccountLast4,
        String bankIfsc,
        String bankName,
        BigDecimal payRateMonthly,
        String paymentMethod,
        String tdsSection,
        BigDecimal tdsRateOverride,
        Boolean epfEnabled,
        Boolean esiEnabled,
        String uan,
        String esiNumber,
        String departmentId,
        String designationId,
        String managerEmployeeId,
        LocalDate contractStart,
        LocalDate contractEnd,
        String status,
        String portalEmail,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Portal-token expiry (V30); null = no token minted or a legacy never-expiring token. The token hash is NEVER exposed. */
        OffsetDateTime portalTokenExpiresAt,
        /** Source employee id when created from-employee (V32/U3); null for directly created contractors. */
        String sourceEmployeeId) {
}
