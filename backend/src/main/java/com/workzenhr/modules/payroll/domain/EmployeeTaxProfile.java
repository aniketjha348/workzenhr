package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_tax_profiles", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "employee_id", "financial_year"}))
public class EmployeeTaxProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "financial_year")
    private String financialYear;

    @Column(name = "regime")
    private String regime;

    @Column(name = "rent_paid_annual", precision = 14, scale = 2)
    private BigDecimal rentPaidAnnual;

    @Column(name = "metro_city")
    private Boolean metroCity;

    @Column(name = "prior_employer_income", precision = 14, scale = 2)
    private BigDecimal priorEmployerIncome;

    @Column(name = "prior_employer_tds", precision = 14, scale = 2)
    private BigDecimal priorEmployerTds;

    @Column(name = "other_income", precision = 14, scale = 2)
    private BigDecimal otherIncome;

    @Column(name = "house_property_loss", precision = 14, scale = 2)
    private BigDecimal housePropertyLoss;

    @Column(name = "declarations", columnDefinition = "TEXT")
    private String declarations;

    @Column(name = "declaration_status")
    private String declarationStatus;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "submitted_by_email")
    private String submittedByEmail;

    @Column(name = "reviewed_by_email")
    private String reviewedByEmail;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_note")
    private String reviewNote;

    /**
     * Wave AC: senior-citizen flag (60+) selecting the higher old-regime
     * basic exemption slab in TDS projection. Null = not declared (engine
     * reads it as false).
     */
    @Column(name = "is_senior_self")
    private Boolean isSeniorSelf;

    /** Wave AC: very-senior-citizen flag (80+). Null = not declared. */
    @Column(name = "is_very_senior_self")
    private Boolean isVerySeniorSelf;

    /**
     * Wave AC: special-rate income (e.g. capital gains taxed at a flat
     * rate) excluded from the section 87A rebate threshold. Null/absent =
     * no special-rate income declared.
     */
    @Column(name = "special_rate_income_annual", precision = 14, scale = 2)
    private BigDecimal specialRateIncomeAnnual;

    @Column(name = "updated_by_email")
    private String updatedByEmail;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public EmployeeTaxProfile() {
    }

    public EmployeeTaxProfile(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public String getFinancialYear() { return financialYear; }
    public void setFinancialYear(String financialYear) { this.financialYear = financialYear; }

    public String getRegime() { return regime; }
    public void setRegime(String regime) { this.regime = regime; }

    public BigDecimal getRentPaidAnnual() { return rentPaidAnnual; }
    public void setRentPaidAnnual(BigDecimal rentPaidAnnual) { this.rentPaidAnnual = rentPaidAnnual; }

    public Boolean getMetroCity() { return metroCity; }
    public void setMetroCity(Boolean metroCity) { this.metroCity = metroCity; }

    public BigDecimal getPriorEmployerIncome() { return priorEmployerIncome; }
    public void setPriorEmployerIncome(BigDecimal priorEmployerIncome) { this.priorEmployerIncome = priorEmployerIncome; }

    public BigDecimal getPriorEmployerTds() { return priorEmployerTds; }
    public void setPriorEmployerTds(BigDecimal priorEmployerTds) { this.priorEmployerTds = priorEmployerTds; }

    public BigDecimal getOtherIncome() { return otherIncome; }
    public void setOtherIncome(BigDecimal otherIncome) { this.otherIncome = otherIncome; }

    public BigDecimal getHousePropertyLoss() { return housePropertyLoss; }
    public void setHousePropertyLoss(BigDecimal housePropertyLoss) { this.housePropertyLoss = housePropertyLoss; }

    public String getDeclarations() { return declarations; }
    public void setDeclarations(String declarations) { this.declarations = declarations; }

    public String getDeclarationStatus() { return declarationStatus; }
    public void setDeclarationStatus(String declarationStatus) { this.declarationStatus = declarationStatus; }

    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }

    public String getSubmittedByEmail() { return submittedByEmail; }
    public void setSubmittedByEmail(String submittedByEmail) { this.submittedByEmail = submittedByEmail; }

    public String getReviewedByEmail() { return reviewedByEmail; }
    public void setReviewedByEmail(String reviewedByEmail) { this.reviewedByEmail = reviewedByEmail; }

    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }

    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }

    public Boolean getIsSeniorSelf() { return isSeniorSelf; }
    public void setIsSeniorSelf(Boolean isSeniorSelf) { this.isSeniorSelf = isSeniorSelf; }

    public Boolean getIsVerySeniorSelf() { return isVerySeniorSelf; }
    public void setIsVerySeniorSelf(Boolean isVerySeniorSelf) { this.isVerySeniorSelf = isVerySeniorSelf; }

    public BigDecimal getSpecialRateIncomeAnnual() { return specialRateIncomeAnnual; }
    public void setSpecialRateIncomeAnnual(BigDecimal specialRateIncomeAnnual) { this.specialRateIncomeAnnual = specialRateIncomeAnnual; }

    public String getUpdatedByEmail() { return updatedByEmail; }
    public void setUpdatedByEmail(String updatedByEmail) { this.updatedByEmail = updatedByEmail; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
