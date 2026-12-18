package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_payslips", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "payroll_run_id", "employee_id"}))
public class Payslip {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "payroll_run_id")
    private String payrollRunId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "working_days")
    private Integer workingDays;

    @Column(name = "paid_days", precision = 14, scale = 2)
    private BigDecimal paidDays;

    @Column(name = "lop_days", precision = 14, scale = 2)
    private BigDecimal lopDays;

    @Column(name = "basic", precision = 14, scale = 2)
    private BigDecimal basic;

    @Column(name = "hra", precision = 14, scale = 2)
    private BigDecimal hra;

    @Column(name = "allowances", precision = 14, scale = 2)
    private BigDecimal allowances;

    @Column(name = "variable_pay", precision = 14, scale = 2)
    private BigDecimal variablePay;

    @Column(name = "gross", precision = 14, scale = 2)
    private BigDecimal gross;

    @Column(name = "pf_employee", precision = 14, scale = 2)
    private BigDecimal pfEmployee;

    @Column(name = "esi_employee", precision = 14, scale = 2)
    private BigDecimal esiEmployee;

    @Column(name = "tds", precision = 14, scale = 2)
    private BigDecimal tds;

    @Column(name = "professional_tax", precision = 14, scale = 2)
    private BigDecimal professionalTax;

    @Column(name = "lwf", precision = 14, scale = 2)
    private BigDecimal lwf;

    @Column(name = "other_deductions", precision = 14, scale = 2)
    private BigDecimal otherDeductions;

    @Column(name = "total_deductions", precision = 14, scale = 2)
    private BigDecimal totalDeductions;

    @Column(name = "net", precision = 14, scale = 2)
    private BigDecimal net;

    @Column(name = "employer_pf", precision = 14, scale = 2)
    private BigDecimal employerPf;

    @Column(name = "employer_esi", precision = 14, scale = 2)
    private BigDecimal employerEsi;

    @Column(name = "lwf_employer", precision = 14, scale = 2)
    private BigDecimal lwfEmployer;

    @Column(name = "pf_wages", precision = 14, scale = 2)
    private BigDecimal pfWages;

    @Column(name = "eps_wages", precision = 14, scale = 2)
    private BigDecimal epsWages;

    @Column(name = "esi_wages", precision = 14, scale = 2)
    private BigDecimal esiWages;

    @Column(name = "edli", precision = 14, scale = 2)
    private BigDecimal edli;

    @Column(name = "gratuity_provision", precision = 14, scale = 2)
    private BigDecimal gratuityProvision;

    @Column(name = "statutory_bonus", precision = 14, scale = 2)
    private BigDecimal statutoryBonus;

    @Column(name = "rule_version")
    private Integer ruleVersion;

    @Column(name = "payment_status")
    private String paymentStatus;

    @Column(name = "payment_date")
    private LocalDate paymentDate;

    @Column(name = "payment_reference")
    private String paymentReference;

    @Column(name = "payment_failure_reason")
    private String paymentFailureReason;

    /**
     * Why this employee's payment is deliberately held (payment status HELD),
     * never a bank failure. Null unless a hold was recorded; see V57.
     */
    @Column(name = "payment_hold_reason")
    private String paymentHoldReason;

    /**
     * Wave AC: template used to evaluate this payslip (null in legacy
     * four-bucket mode). Composite-FK enforced in V4 against
     * {@code payroll_salary_templates}.
     */
    @Column(name = "template_id")
    private String templateId;

    /**
     * Wave AC: immutable calculation snapshot - JSON array of the evaluated
     * component lines (key/category/amount, full-month amounts) at compute
     * time. Later template edits never rewrite this history.
     */
    @Column(name = "calculation_snapshot", columnDefinition = "TEXT")
    private String calculationSnapshot;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public Payslip() {
    }

    public Payslip(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getPayrollRunId() { return payrollRunId; }
    public void setPayrollRunId(String payrollRunId) { this.payrollRunId = payrollRunId; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public Integer getWorkingDays() { return workingDays; }
    public void setWorkingDays(Integer workingDays) { this.workingDays = workingDays; }

    public BigDecimal getPaidDays() { return paidDays; }
    public void setPaidDays(BigDecimal paidDays) { this.paidDays = paidDays; }

    public BigDecimal getLopDays() { return lopDays; }
    public void setLopDays(BigDecimal lopDays) { this.lopDays = lopDays; }

    public BigDecimal getBasic() { return basic; }
    public void setBasic(BigDecimal basic) { this.basic = basic; }

    public BigDecimal getHra() { return hra; }
    public void setHra(BigDecimal hra) { this.hra = hra; }

    public BigDecimal getAllowances() { return allowances; }
    public void setAllowances(BigDecimal allowances) { this.allowances = allowances; }

    public BigDecimal getVariablePay() { return variablePay; }
    public void setVariablePay(BigDecimal variablePay) { this.variablePay = variablePay; }

    public BigDecimal getGross() { return gross; }
    public void setGross(BigDecimal gross) { this.gross = gross; }

    public BigDecimal getPfEmployee() { return pfEmployee; }
    public void setPfEmployee(BigDecimal pfEmployee) { this.pfEmployee = pfEmployee; }

    public BigDecimal getEsiEmployee() { return esiEmployee; }
    public void setEsiEmployee(BigDecimal esiEmployee) { this.esiEmployee = esiEmployee; }

    public BigDecimal getTds() { return tds; }
    public void setTds(BigDecimal tds) { this.tds = tds; }

    public BigDecimal getProfessionalTax() { return professionalTax; }
    public void setProfessionalTax(BigDecimal professionalTax) { this.professionalTax = professionalTax; }

    public BigDecimal getLwf() { return lwf; }
    public void setLwf(BigDecimal lwf) { this.lwf = lwf; }

    public BigDecimal getOtherDeductions() { return otherDeductions; }
    public void setOtherDeductions(BigDecimal otherDeductions) { this.otherDeductions = otherDeductions; }

    public BigDecimal getTotalDeductions() { return totalDeductions; }
    public void setTotalDeductions(BigDecimal totalDeductions) { this.totalDeductions = totalDeductions; }

    public BigDecimal getNet() { return net; }
    public void setNet(BigDecimal net) { this.net = net; }

    public BigDecimal getEmployerPf() { return employerPf; }
    public void setEmployerPf(BigDecimal employerPf) { this.employerPf = employerPf; }

    public BigDecimal getEmployerEsi() { return employerEsi; }
    public void setEmployerEsi(BigDecimal employerEsi) { this.employerEsi = employerEsi; }

    public BigDecimal getLwfEmployer() { return lwfEmployer; }
    public void setLwfEmployer(BigDecimal lwfEmployer) { this.lwfEmployer = lwfEmployer; }

    public BigDecimal getPfWages() { return pfWages; }
    public void setPfWages(BigDecimal pfWages) { this.pfWages = pfWages; }

    public BigDecimal getEpsWages() { return epsWages; }
    public void setEpsWages(BigDecimal epsWages) { this.epsWages = epsWages; }

    public BigDecimal getEsiWages() { return esiWages; }
    public void setEsiWages(BigDecimal esiWages) { this.esiWages = esiWages; }

    public BigDecimal getEdli() { return edli; }
    public void setEdli(BigDecimal edli) { this.edli = edli; }

    public BigDecimal getGratuityProvision() { return gratuityProvision; }
    public void setGratuityProvision(BigDecimal gratuityProvision) { this.gratuityProvision = gratuityProvision; }

    public BigDecimal getStatutoryBonus() { return statutoryBonus; }
    public void setStatutoryBonus(BigDecimal statutoryBonus) { this.statutoryBonus = statutoryBonus; }

    public Integer getRuleVersion() { return ruleVersion; }
    public void setRuleVersion(Integer ruleVersion) { this.ruleVersion = ruleVersion; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public LocalDate getPaymentDate() { return paymentDate; }
    public void setPaymentDate(LocalDate paymentDate) { this.paymentDate = paymentDate; }

    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }

    public String getPaymentFailureReason() { return paymentFailureReason; }
    public void setPaymentFailureReason(String paymentFailureReason) { this.paymentFailureReason = paymentFailureReason; }

    public String getPaymentHoldReason() { return paymentHoldReason; }
    public void setPaymentHoldReason(String paymentHoldReason) { this.paymentHoldReason = paymentHoldReason; }

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }

    public String getCalculationSnapshot() { return calculationSnapshot; }
    public void setCalculationSnapshot(String calculationSnapshot) { this.calculationSnapshot = calculationSnapshot; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
