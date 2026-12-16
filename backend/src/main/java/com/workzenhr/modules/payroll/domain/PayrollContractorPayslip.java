package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One generated contractor payslip (Wave R4; table
 * {@code payroll_contractor_payslip} from V22).
 *
 * <p>Amounts are the {@code ContractorTdsCalculator} output frozen at
 * generation time ({@code tdsRateApplied} snapshots the rate in force, so a
 * later profile edit never rewrites history). Uniqueness is run-scoped
 * since V25 (partial indexes — JPA cannot express them, hence no
 * {@code @UniqueConstraint} here, the V19 {@code PayrollRun} precedent):
 * {@code UNIQUE (tenant_id, contractor_id, payroll_run_id) WHERE
 * payroll_run_id IS NOT NULL} plus {@code UNIQUE (tenant_id, contractor_id,
 * period_year, period_month) WHERE payroll_run_id IS NULL}. So a contractor
 * gets exactly one payslip per RUN — an OFF_CYCLE/BONUS/FINAL_SETTLEMENT run
 * may pay a second same-period payout, while re-generating the same run
 * still cannot double-pay. {@code payrollRunId} stays nullable for run-less
 * generation, whose per-period guard is the second partial index.</p>
 */
@Entity
@Table(name = "payroll_contractor_payslip")
public class PayrollContractorPayslip {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "contractor_id")
    private String contractorId;

    /** Owning payroll run, or null for run-less generation. */
    @Column(name = "payroll_run_id")
    private String payrollRunId;

    @Column(name = "period_year")
    private Integer periodYear;

    @Column(name = "period_month")
    private Integer periodMonth;

    @Column(name = "gross", precision = 14, scale = 2)
    private BigDecimal gross;

    @Column(name = "tds", precision = 14, scale = 2)
    private BigDecimal tds;

    /** Rate actually applied at generation (fraction; 0 when exempt/NONE). */
    @Column(name = "tds_rate_applied", precision = 14, scale = 4)
    private BigDecimal tdsRateApplied;

    @Column(name = "pf_employee", precision = 14, scale = 2)
    private BigDecimal pfEmployee;

    @Column(name = "esi_employee", precision = 14, scale = 2)
    private BigDecimal esiEmployee;

    @Column(name = "total_deductions", precision = 14, scale = 2)
    private BigDecimal totalDeductions;

    @Column(name = "net", precision = 14, scale = 2)
    private BigDecimal net;

    @Column(name = "employer_pf", precision = 14, scale = 2)
    private BigDecimal employerPf;

    @Column(name = "employer_esi", precision = 14, scale = 2)
    private BigDecimal employerEsi;

    @Column(name = "edli", precision = 14, scale = 2)
    private BigDecimal edli;

    /** PENDING | PAID | FAILED | SKIPPED. */
    @Column(name = "payment_status")
    private String paymentStatus;

    @Column(name = "paid_date")
    private LocalDate paidDate;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public PayrollContractorPayslip() {
    }

    public PayrollContractorPayslip(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getContractorId() { return contractorId; }
    public void setContractorId(String contractorId) { this.contractorId = contractorId; }

    public String getPayrollRunId() { return payrollRunId; }
    public void setPayrollRunId(String payrollRunId) { this.payrollRunId = payrollRunId; }

    public Integer getPeriodYear() { return periodYear; }
    public void setPeriodYear(Integer periodYear) { this.periodYear = periodYear; }

    public Integer getPeriodMonth() { return periodMonth; }
    public void setPeriodMonth(Integer periodMonth) { this.periodMonth = periodMonth; }

    public BigDecimal getGross() { return gross; }
    public void setGross(BigDecimal gross) { this.gross = gross; }

    public BigDecimal getTds() { return tds; }
    public void setTds(BigDecimal tds) { this.tds = tds; }

    public BigDecimal getTdsRateApplied() { return tdsRateApplied; }
    public void setTdsRateApplied(BigDecimal tdsRateApplied) { this.tdsRateApplied = tdsRateApplied; }

    public BigDecimal getPfEmployee() { return pfEmployee; }
    public void setPfEmployee(BigDecimal pfEmployee) { this.pfEmployee = pfEmployee; }

    public BigDecimal getEsiEmployee() { return esiEmployee; }
    public void setEsiEmployee(BigDecimal esiEmployee) { this.esiEmployee = esiEmployee; }

    public BigDecimal getTotalDeductions() { return totalDeductions; }
    public void setTotalDeductions(BigDecimal totalDeductions) { this.totalDeductions = totalDeductions; }

    public BigDecimal getNet() { return net; }
    public void setNet(BigDecimal net) { this.net = net; }

    public BigDecimal getEmployerPf() { return employerPf; }
    public void setEmployerPf(BigDecimal employerPf) { this.employerPf = employerPf; }

    public BigDecimal getEmployerEsi() { return employerEsi; }
    public void setEmployerEsi(BigDecimal employerEsi) { this.employerEsi = employerEsi; }

    public BigDecimal getEdli() { return edli; }
    public void setEdli(BigDecimal edli) { this.edli = edli; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public LocalDate getPaidDate() { return paidDate; }
    public void setPaidDate(LocalDate paidDate) { this.paidDate = paidDate; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
