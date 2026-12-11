package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One persisted arrears delta line folded into a payout run's payslip
 * (Wave W4; table {@code payroll_arrears_lines} from V17).
 *
 * <p>One table holds two row shapes: component rows (one per non-zero
 * component delta of a past period) and a single {@code __STATUTORY__} row
 * per period whose {@code statutoryDeltasJson} carries every statutory /
 * employer delta plus the past-period net delta (TDS treatment: past-period
 * delta, {@code ArrearsResult.deltaNet}). The statutory row is not additive
 * with the component rows. {@code sourcePayslipId} is null for NEW_JOINEE
 * rows (no past payslip exists); {@code revisedStructureId} records the
 * structure that governed the revised recompute for audit. Double-pay
 * guards are the partial unique indexes in V17 (see the migration header
 * for the rationale); {@code payoutRunId} is stable across recalculate.
 * No {@code uniqueConstraints} are declared here: the guards are partial
 * indexes, which JPA cannot express, mirroring {@link EmployeeLoan}
 * declaring none.
 */
@Entity
@Table(name = "payroll_arrears_lines")
public class PayrollArrearsLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "payout_run_id")
    private String payoutRunId;

    @Column(name = "source_payslip_id")
    private String sourcePayslipId;

    @Column(name = "revised_structure_id")
    private String revisedStructureId;

    @Column(name = "period_year")
    private Integer periodYear;

    @Column(name = "period_month")
    private Integer periodMonth;

    /** REVISION | NEW_JOINEE (calculator PeriodKind names). */
    @Column(name = "kind")
    private String kind;

    /** Component key, or {@code __STATUTORY__} for the per-period statutory row. */
    @Column(name = "component_key")
    private String componentKey;

    /** EARNING / DEDUCTION / ... for component rows; STATUTORY for the statutory row. */
    @Column(name = "category")
    private String category;

    @Column(name = "finalized_amount", precision = 14, scale = 2)
    private BigDecimal finalizedAmount;

    @Column(name = "revised_amount", precision = 14, scale = 2)
    private BigDecimal revisedAmount;

    @Column(name = "delta_amount", precision = 14, scale = 2)
    private BigDecimal deltaAmount;

    /** Statutory/employer delta map as JSON; only on the __STATUTORY__ row. */
    @Column(name = "statutory_deltas_json", columnDefinition = "TEXT")
    private String statutoryDeltasJson;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public PayrollArrearsLine() {
    }

    public PayrollArrearsLine(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getPayoutRunId() { return payoutRunId; }
    public void setPayoutRunId(String payoutRunId) { this.payoutRunId = payoutRunId; }

    public String getSourcePayslipId() { return sourcePayslipId; }
    public void setSourcePayslipId(String sourcePayslipId) { this.sourcePayslipId = sourcePayslipId; }

    public String getRevisedStructureId() { return revisedStructureId; }
    public void setRevisedStructureId(String revisedStructureId) { this.revisedStructureId = revisedStructureId; }

    public Integer getPeriodYear() { return periodYear; }
    public void setPeriodYear(Integer periodYear) { this.periodYear = periodYear; }

    public Integer getPeriodMonth() { return periodMonth; }
    public void setPeriodMonth(Integer periodMonth) { this.periodMonth = periodMonth; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public String getComponentKey() { return componentKey; }
    public void setComponentKey(String componentKey) { this.componentKey = componentKey; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public BigDecimal getFinalizedAmount() { return finalizedAmount; }
    public void setFinalizedAmount(BigDecimal finalizedAmount) { this.finalizedAmount = finalizedAmount; }

    public BigDecimal getRevisedAmount() { return revisedAmount; }
    public void setRevisedAmount(BigDecimal revisedAmount) { this.revisedAmount = revisedAmount; }

    public BigDecimal getDeltaAmount() { return deltaAmount; }
    public void setDeltaAmount(BigDecimal deltaAmount) { this.deltaAmount = deltaAmount; }

    public String getStatutoryDeltasJson() { return statutoryDeltasJson; }
    public void setStatutoryDeltasJson(String statutoryDeltasJson) { this.statutoryDeltasJson = statutoryDeltasJson; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
