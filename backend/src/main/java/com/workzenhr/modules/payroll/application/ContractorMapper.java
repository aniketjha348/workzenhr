package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.domain.ContractorTdsChallan;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * Contractor entity ↔ DTO mapping + shared validation helpers (Wave R4).
 * Package-private like {@link PayrollMapper}; this slice adds NEW files
 * only, so the contractor mapping lives here rather than in PayrollMapper.
 * The full bank account number is never mapped into a response.
 */
final class ContractorMapper {

    static final Set<String> PAYMENT_METHODS = Set.of("BANK_TRANSFER", "CASH", "CHEQUE", "MANUAL");
    static final String DEFAULT_PAYMENT_METHOD = "BANK_TRANSFER";

    private ContractorMapper() {
    }

    static ContractorResponse contractor(PayrollContractor c) {
        return new ContractorResponse(
                c.getId(), c.getTenantId(), c.getContractorCode(), c.getName(), c.getEmail(), c.getPhone(),
                c.getPan(), c.getBankAccountLast4(), c.getBankIfsc(), c.getBankName(),
                c.getPayRateMonthly(), c.getPaymentMethod(), c.getTdsSection(), c.getTdsRateOverride(),
                c.getEpfEnabled(), c.getEsiEnabled(), c.getUan(), c.getEsiNumber(),
                c.getDepartmentId(), c.getDesignationId(), c.getManagerEmployeeId(),
                c.getContractStart(), c.getContractEnd(), c.getStatus(), c.getPortalEmail(),
                c.getCreatedAt(), c.getUpdatedAt(), c.getPortalTokenExpiresAt(), c.getSourceEmployeeId());
    }

    static ContractorPayslipResponse contractorPayslip(PayrollContractorPayslip p) {
        return new ContractorPayslipResponse(
                p.getId(), p.getContractorId(), p.getPayrollRunId(), p.getPeriodYear(), p.getPeriodMonth(),
                p.getGross(), p.getTds(), p.getTdsRateApplied(), p.getPfEmployee(), p.getEsiEmployee(),
                p.getTotalDeductions(), p.getNet(), p.getEmployerPf(), p.getEmployerEsi(), p.getEdli(),
                p.getPaymentStatus(), p.getPaidDate(), p.getCreatedAt());
    }

    static ContractorTdsChallanResponse contractorChallan(ContractorTdsChallan c) {
        return new ContractorTdsChallanResponse(
                c.getId(), c.getFyLabel(), c.getQuarter(), c.getChallanSerial(), c.getBsrCode(),
                c.getChallanDate(), c.getAmount(), c.getInterest(), c.getPaymentMethod(),
                c.getCreatedBy(), c.getCreatedAt(), c.getUpdatedAt());
    }

    /** Derived display fragment: last up-to-4 chars of the (trimmed) account number. */
    static String bankAccountLast4(String accountNumber) {
        String trimmed = PayrollMapper.trimToNull(accountNumber);
        if (trimmed == null) {
            return null;
        }
        String digits = trimmed.replaceAll("\\s+", "");
        return digits.length() <= 4 ? digits : digits.substring(digits.length() - 4);
    }

    static String paymentMethod(String raw, boolean required) {
        String normalized = PayrollMapper.trimToNull(raw);
        if (normalized == null) {
            if (required) {
                throw invalid("Payment method is required.");
            }
            return null;
        }
        String upper = normalized.toUpperCase(Locale.ROOT);
        if (!PAYMENT_METHODS.contains(upper)) {
            throw invalid("Payment method must be one of BANK_TRANSFER, CASH, CHEQUE, MANUAL.");
        }
        return upper;
    }

    /** Validates an override fraction; returns it unchanged (null allowed = section rate). */
    static BigDecimal tdsRateOverride(BigDecimal rate) {
        if (rate == null) {
            return null;
        }
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw invalid("TDS rate override must be a fraction between 0 and 1 (0.05 = 5%).");
        }
        return rate;
    }

    static BusinessException invalid(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }
}
