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
@Table(name = "payroll_salary_structures", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "employee_id", "effective_from"}))
public class SalaryStructure {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "basic_monthly", precision = 14, scale = 2)
    private BigDecimal basicMonthly;

    @Column(name = "hra_monthly", precision = 14, scale = 2)
    private BigDecimal hraMonthly;

    @Column(name = "other_allowances_monthly", precision = 14, scale = 2)
    private BigDecimal otherAllowancesMonthly;

    @Column(name = "variable_pay_monthly", precision = 14, scale = 2)
    private BigDecimal variablePayMonthly;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(name = "note")
    private String note;

    /**
     * Wave AC: per-employee salary template link (nullable). When set, pay
     * runs evaluate this template for the employee; otherwise the tenant's
     * default template applies; with neither, the legacy four-bucket
     * amounts are used. Composite-FK enforced in V4 against
     * {@code payroll_salary_templates}.
     */
    @Column(name = "template_id")
    private String templateId;

    /**
     * Wave AC: explicit monthly CTC used as the {@code PERCENT_OF_CTC} /
     * {@code BALANCE_OF_CTC} basis. Null = fall back to the legacy
     * four-bucket gross as the documented CTC proxy.
     */
    @Column(name = "ctc_monthly", precision = 14, scale = 2)
    private BigDecimal ctcMonthly;

    /**
     * Wave AD: per-employee divisor override (working days for this
     * employee's proration). Null = use the run's divisor (rule-pack
     * processing mode: ACTUAL / FIXED_26 / FIXED_30 / FIXED). Validated
     * 1..31 at structure create; columns added in V5.
     */
    @Column(name = "divisor_working_days")
    private Integer divisorWorkingDays;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public SalaryStructure() {
    }

    public SalaryStructure(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public BigDecimal getBasicMonthly() { return basicMonthly; }
    public void setBasicMonthly(BigDecimal basicMonthly) { this.basicMonthly = basicMonthly; }

    public BigDecimal getHraMonthly() { return hraMonthly; }
    public void setHraMonthly(BigDecimal hraMonthly) { this.hraMonthly = hraMonthly; }

    public BigDecimal getOtherAllowancesMonthly() { return otherAllowancesMonthly; }
    public void setOtherAllowancesMonthly(BigDecimal otherAllowancesMonthly) { this.otherAllowancesMonthly = otherAllowancesMonthly; }

    public BigDecimal getVariablePayMonthly() { return variablePayMonthly; }
    public void setVariablePayMonthly(BigDecimal variablePayMonthly) { this.variablePayMonthly = variablePayMonthly; }

    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public String getTemplateId() { return templateId; }
    public void setTemplateId(String templateId) { this.templateId = templateId; }

    public BigDecimal getCtcMonthly() { return ctcMonthly; }
    public void setCtcMonthly(BigDecimal ctcMonthly) { this.ctcMonthly = ctcMonthly; }

    public Integer getDivisorWorkingDays() { return divisorWorkingDays; }
    public void setDivisorWorkingDays(Integer divisorWorkingDays) { this.divisorWorkingDays = divisorWorkingDays; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
