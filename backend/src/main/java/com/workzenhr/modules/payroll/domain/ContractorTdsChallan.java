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
 * One contractor-TDS challan deposit (V30; table {@code contractor_tds_challan})
 * — the 26Q challan register for contractor §393/194J TDS, mirroring the
 * salary {@code payroll_tds_challans} register (soft delete via
 * {@code deletedAt}, serial unique per tenant/FY/quarter among live rows).
 *
 * <p>FY quarters are Indian financial-year quarters (Apr–Mar): {@code fyLabel}
 * is the {@code YYYY-YY} label (e.g. {@code 2026-27}) and {@code quarter}
 * 1–4 (Q1 = Apr–Jun … Q4 = Jan–Mar of the following calendar year). The
 * unique serial guard is a PARTIAL unique index
 * ({@code WHERE deleted_at IS NULL}) in V30 — JPA cannot express it, hence
 * no {@code @UniqueConstraint} here (the V25 payslip precedent); the service
 * pre-checks it and answers 409. {@code amount} is the TDS principal
 * deposited; {@code interest} (late-deposit interest) is tracked separately
 * and never counted as deposited TDS. No FVU/26Q file generation exists —
 * this register plus the quarterly deducted-vs-deposited summary is the
 * deliverable (mirrors the salary {@code TdsReturnService} honesty note).</p>
 */
@Entity
@Table(name = "contractor_tds_challan")
public class ContractorTdsChallan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    /** Financial-year label, e.g. {@code 2026-27} (FY Apr 2026–Mar 2027). */
    @Column(name = "fy_label")
    private String fyLabel;

    /** FY quarter 1–4 (Q1 Apr–Jun, Q2 Jul–Sep, Q3 Oct–Dec, Q4 Jan–Mar). */
    @Column(name = "quarter")
    private Integer quarter;

    @Column(name = "challan_serial")
    private String challanSerial;

    /** Bank-branch BSR code of the deposit branch; nullable (as recorded). */
    @Column(name = "bsr_code")
    private String bsrCode;

    @Column(name = "challan_date")
    private LocalDate challanDate;

    /** TDS principal deposited. */
    @Column(name = "amount", precision = 14, scale = 2)
    private BigDecimal amount;

    /** Late-deposit interest deposited, tracked separately from principal. */
    @Column(name = "interest", precision = 14, scale = 2)
    private BigDecimal interest;

    /** How the deposit was paid (e.g. e-pay), free-form; nullable. */
    @Column(name = "payment_method")
    private String paymentMethod;

    /** Recording actor (session email at create time). */
    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Soft-delete marker (salary-challan precedent); null = live row. */
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public ContractorTdsChallan() {
    }

    public ContractorTdsChallan(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getFyLabel() { return fyLabel; }
    public void setFyLabel(String fyLabel) { this.fyLabel = fyLabel; }

    public Integer getQuarter() { return quarter; }
    public void setQuarter(Integer quarter) { this.quarter = quarter; }

    public String getChallanSerial() { return challanSerial; }
    public void setChallanSerial(String challanSerial) { this.challanSerial = challanSerial; }

    public String getBsrCode() { return bsrCode; }
    public void setBsrCode(String bsrCode) { this.bsrCode = bsrCode; }

    public LocalDate getChallanDate() { return challanDate; }
    public void setChallanDate(LocalDate challanDate) { this.challanDate = challanDate; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public BigDecimal getInterest() { return interest; }
    public void setInterest(BigDecimal interest) { this.interest = interest; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
