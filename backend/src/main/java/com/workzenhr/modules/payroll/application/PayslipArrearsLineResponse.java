package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * One persisted arrears line of a payslip (Wave F5 read path; mirrors
 * {@code PayrollArrearsLine} from V17). Component rows carry the
 * finalized -> revised -> delta amounts of one past-period component; the
 * per-period {@code __STATUTORY__} row additionally carries
 * {@code statutoryDeltasJson} (the delta map written by the arrears
 * assembler: deltaGross/deltaPfEmployee/deltaEsiEmployee/
 * deltaProfessionalTax/deltaTds/deltaNet/...). The statutory row is not
 * additive with the component rows.
 */
public record PayslipArrearsLineResponse(String id, String payoutRunId, String sourcePayslipId, String revisedStructureId, Integer periodYear, Integer periodMonth, String kind, String componentKey, String category, BigDecimal finalizedAmount, BigDecimal revisedAmount, BigDecimal deltaAmount, String statutoryDeltasJson) {
}
