package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.domain.TaxCertificate;
import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.domain.TemplateComponent;

import java.math.BigDecimal;
import java.util.List;

/**
 * Entity → DTO mapping and shared paging/tenant helpers for the payroll
 * services. Kept package-private: the module's public surface is the service
 * interfaces plus the DTO records.
 *
 * <p>Money is passed through unchanged ({@link BigDecimal}, never re-scaled
 * here); dates are formatted ISO-8601 like the TS layer serialised them.
 */
final class PayrollMapper {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private PayrollMapper() {
    }

    static String tenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant is required.");
        }
        return tenantId.trim();
    }

    static int page(Integer page) {
        return page == null ? 1 : Math.max(1, page);
    }

    static int pageSize(Integer pageSize) {
        return pageSize == null
                ? DEFAULT_PAGE_SIZE
                : Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize));
    }

    static SalaryComponentResponse component(SalaryComponent component) {
        return new SalaryComponentResponse(component.getId(), component.getKey(), component.getName(),
                component.getCategory(), component.getIsTaxable(), component.getInPfWage(),
                component.getInEsiWage(), component.getInBonusWage(), component.getDefaultKind(),
                component.getSortOrder(), component.getGlExpenseAccount(),
                component.getGlLiabilityAccount(), component.getCreatedAt(), component.getUpdatedAt());
    }

    static TemplateComponentResponse templateLine(TemplateComponent line) {
        return new TemplateComponentResponse(line.getId(), line.getTemplateId(), line.getComponentId(),
                line.getKind(), line.getValue(), line.getFormula(), line.getSortOrder());
    }

    static SalaryStructureResponse structure(SalaryStructure structure) {
        return new SalaryStructureResponse(structure.getId(), structure.getEmployeeId(),
                structure.getBasicMonthly(), structure.getHraMonthly(), structure.getOtherAllowancesMonthly(),
                structure.getVariablePayMonthly(), structure.getEffectiveFrom(), structure.getNote(),
                structure.getCreatedAt(), structure.getTemplateId(), structure.getCtcMonthly(),
                structure.getDivisorWorkingDays());
    }

    static PayrollRuleResponse rule(PayrollRule rule) {
        return new PayrollRuleResponse(rule.getId(), rule.getVersion(), rule.getName(), rule.getConfig(),
                rule.getEffectiveFrom(), rule.getIsActive(), rule.getCreatedAt());
    }

    static EmployeeLoanResponse loan(EmployeeLoan loan, List<LoanInstallment> installments) {
        BigDecimal recovered = installments.stream()
                .filter(installment -> "RECOVERED".equals(installment.getStatus()))
                .map(installment -> installment.getAmount() == null ? BigDecimal.ZERO : installment.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long pending = installments.stream()
                .filter(installment -> "PENDING".equals(installment.getStatus()))
                .count();
        return new EmployeeLoanResponse(loan.getId(), loan.getEmployeeId(), loan.getKind(),
                loan.getPrincipal(), loan.getInterestRate(), loan.getEmiAmount(), loan.getTenureMonths(),
                loan.getStartDate(), loan.getOutstandingPrincipal(), loan.getStatus(), loan.getReason(),
                loan.getCreatedByEmail(), loan.getApprovedByEmail(), loan.getApprovedAt(), loan.getClosedAt(),
                loan.getCreatedAt(), recovered, installments.size(), (int) pending);
    }

    static LoanInstallmentResponse installment(LoanInstallment installment) {
        return new LoanInstallmentResponse(installment.getId(), installment.getPeriodMonth(),
                installment.getPeriodYear(), installment.getPrincipalPortion(), installment.getInterestPortion(),
                installment.getAmount(), installment.getStatus(), installment.getPayrollRunId(),
                installment.getRecoveredAt());
    }

    static PayrollRunResponse run(PayrollRun run) {
        return new PayrollRunResponse(run.getId(), run.getPeriodMonth(), run.getPeriodYear(), run.getStatus(),
                run.getWorkingDays(), run.getEmployeeCount(), run.getTotalGross(), run.getTotalDeductions(),
                run.getTotalTds(), run.getTotalNet(), run.getEmployerCost(), run.getProcessedBy(),
                run.getApprovedBy(), run.getPaidAt(), run.getComputeStatus(), run.getLastComputeError(),
                run.getComputedAt(), run.getLockedAt(), run.getReversedAt(), run.getReversalReason(),
                run.getCreatedAt(), runTypeOf(run), run.getPayGroupId());
    }

    /** Wave R1: null runType (legacy in-memory/pre-V19 rows) reads as REGULAR. */
    static String runTypeOf(PayrollRun run) {
        String type = run == null ? null : PayrollMapper.trimToNull(run.getRunType());
        return type == null ? "REGULAR" : type.toUpperCase(java.util.Locale.ROOT);
    }

    static PayrollPayGroupResponse payGroup(PayrollPayGroup group) {
        return new PayrollPayGroupResponse(group.getId(), group.getName(), group.getCriteriaType(),
                group.getCriteriaValue(), group.getIsActive(), group.getCreatedAt(), group.getUpdatedAt());
    }

    static PayslipResponse payslip(Payslip payslip) {
        return payslip(payslip, false);
    }

    /**
     * Batch-arrears variant (Wave BK follow-up): callers that batch-load
     * arrears presence pass the flag; every other mapping stays false.
     */
    static PayslipResponse payslip(Payslip payslip, boolean hasArrears) {
        return new PayslipResponse(payslip.getId(), payslip.getPayrollRunId(), payslip.getEmployeeId(),
                payslip.getWorkingDays(), payslip.getPaidDays(), payslip.getLopDays(), payslip.getBasic(),
                payslip.getHra(), payslip.getAllowances(), payslip.getVariablePay(), payslip.getGross(),
                payslip.getPfEmployee(), payslip.getPfWages(), payslip.getEpsWages(), payslip.getEmployerPf(),
                payslip.getEsiEmployee(), payslip.getEsiWages(), payslip.getEmployerEsi(), payslip.getEdli(),
                payslip.getTds(), payslip.getProfessionalTax(), payslip.getLwf(), payslip.getLwfEmployer(),
                payslip.getOtherDeductions(), payslip.getTotalDeductions(), payslip.getNet(),
                payslip.getGratuityProvision(), payslip.getStatutoryBonus(), payslip.getRuleVersion(),
                payslip.getPaymentStatus(), payslip.getPaymentDate(), payslip.getPaymentReference(),
                payslip.getPaymentFailureReason(), payslip.getTemplateId(), payslip.getCalculationSnapshot(),
                hasArrears);
    }

    /** Wave F5: one arrears line mirrors its entity row 1:1 (amounts unchanged). */
    static PayslipArrearsLineResponse arrearsLine(PayrollArrearsLine line) {
        return new PayslipArrearsLineResponse(line.getId(), line.getPayoutRunId(), line.getSourcePayslipId(),
                line.getRevisedStructureId(), line.getPeriodYear(), line.getPeriodMonth(), line.getKind(),
                line.getComponentKey(), line.getCategory(), line.getFinalizedAmount(), line.getRevisedAmount(),
                line.getDeltaAmount(), line.getStatutoryDeltasJson());
    }

    static TaxProfileResponse taxProfile(EmployeeTaxProfile profile) {
        return new TaxProfileResponse(profile.getId(), profile.getEmployeeId(), profile.getFinancialYear(),
                profile.getRegime(), profile.getRentPaidAnnual(), profile.getMetroCity(),
                profile.getPriorEmployerIncome(), profile.getPriorEmployerTds(), profile.getOtherIncome(),
                profile.getHousePropertyLoss(), profile.getDeclarations(), TaxProfileServiceImpl.normalizeStatus(profile.getDeclarationStatus()),
                profile.getSubmittedAt(), profile.getSubmittedByEmail(), profile.getReviewedByEmail(),
                profile.getReviewedAt(), profile.getReviewNote(), profile.getIsSeniorSelf(),
                profile.getIsVerySeniorSelf(), profile.getSpecialRateIncomeAnnual(), profile.getCreatedAt(),
                profile.getUpdatedAt());
    }

    static InvestmentProofResponse proof(InvestmentProof proof) {
        return new InvestmentProofResponse(proof.getId(), proof.getEmployeeId(), proof.getTaxProfileId(),
                proof.getFinancialYear(), proof.getSection(), proof.getLabel(), proof.getAmount(),
                proof.getDocumentId(), TaxProfileServiceImpl.normalizeStatus(proof.getStatus()), proof.getCreatedByEmail(), proof.getReviewedByEmail(),
                proof.getReviewedAt(), proof.getReviewNote(), proof.getCreatedAt(), proof.getUpdatedAt());
    }

    static TdsChallanResponse challan(TdsChallan challan) {
        return new TdsChallanResponse(challan.getId(), challan.getFinancialYear(), challan.getQuarter(),
                challan.getSection(), challan.getChallanSerial(), challan.getBsrCode(), challan.getBin(),
                challan.getDepositDate(), challan.getTdsAmount(), challan.getInterestAmount(),
                challan.getFeeAmount(), challan.getStatus(), challan.getNote(), challan.getCreatedAt(),
                challan.getUpdatedAt());
    }

    static TaxCertificateResponse certificate(TaxCertificate certificate) {
        return new TaxCertificateResponse(certificate.getId(), certificate.getEmployeeId(),
                certificate.getFinancialYear(), certificate.getFormNumber(), certificate.getStatus(),
                certificate.getAuthenticationMethod(), certificate.getSignatoryName(),
                certificate.getControlNumber(), certificate.getIsDuplicate(),
                certificate.getAnnexureIByThisEmployer(), certificate.getFileName(),
                certificate.getMimeType(), certificate.getSizeBytes(), certificate.getTracesDownloadedAt(),
                certificate.getAuthenticatedAt(), certificate.getPublishedAt(), certificate.getSupersedesId(),
                certificate.getCreatedByEmail(), certificate.getCreatedAt());
    }

    /** Wave R1: null/blank runType defaults REGULAR; unknown values fail 400. */
    static String normalizeRunType(String runType) {
        String type = trimToNull(runType);
        type = type == null ? "REGULAR" : type.toUpperCase(java.util.Locale.ROOT);
        if (!java.util.Set.of("REGULAR", "OFF_CYCLE", "BONUS", "FINAL_SETTLEMENT").contains(type)) {
            throw invalid("Unknown runType '" + runType
                    + "'; use REGULAR, OFF_CYCLE, BONUS or FINAL_SETTLEMENT.");
        }
        return type;
    }

    /** Wave R1 maker-checker: preparer cannot approve own run (403); explicit OWNER role exempt. */
    static void requireNotSelfApproval(PayrollRun run, String actorEmail, String actorRole) {
        String actor = trimToNull(actorEmail);
        String preparer = trimToNull(run.getProcessedBy());
        boolean owner = "OWNER".equalsIgnoreCase(trimToNull(actorRole) == null ? "" : trimToNull(actorRole));
        if (!owner && actor != null && preparer != null && preparer.equalsIgnoreCase(actor)) {
            throw new BusinessException("PAYROLL_SELF_APPROVAL", 403,
                    "The preparer of a payroll run cannot approve it; a different approver is required.");
        }
    }

    static BusinessException notFound(String what) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, what + " not found.");
    }

    static BusinessException invalid(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
