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
@Table(name = "payroll_tds_challans")
public class TdsChallan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "financial_year")
    private String financialYear;

    @Column(name = "quarter")
    private Integer quarter;

    @Column(name = "section")
    private String section;

    @Column(name = "challan_serial")
    private String challanSerial;

    @Column(name = "bsr_code")
    private String bsrCode;

    @Column(name = "bin")
    private String bin;

    @Column(name = "deposit_date")
    private LocalDate depositDate;

    @Column(name = "tds_amount", precision = 14, scale = 2)
    private BigDecimal tdsAmount;

    @Column(name = "interest_amount", precision = 14, scale = 2)
    private BigDecimal interestAmount;

    @Column(name = "fee_amount", precision = 14, scale = 2)
    private BigDecimal feeAmount;

    @Column(name = "status")
    private String status;

    @Column(name = "note")
    private String note;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public TdsChallan() {
    }

    public TdsChallan(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getFinancialYear() { return financialYear; }
    public void setFinancialYear(String financialYear) { this.financialYear = financialYear; }

    public Integer getQuarter() { return quarter; }
    public void setQuarter(Integer quarter) { this.quarter = quarter; }

    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }

    public String getChallanSerial() { return challanSerial; }
    public void setChallanSerial(String challanSerial) { this.challanSerial = challanSerial; }

    public String getBsrCode() { return bsrCode; }
    public void setBsrCode(String bsrCode) { this.bsrCode = bsrCode; }

    public String getBin() { return bin; }
    public void setBin(String bin) { this.bin = bin; }

    public LocalDate getDepositDate() { return depositDate; }
    public void setDepositDate(LocalDate depositDate) { this.depositDate = depositDate; }

    public BigDecimal getTdsAmount() { return tdsAmount; }
    public void setTdsAmount(BigDecimal tdsAmount) { this.tdsAmount = tdsAmount; }

    public BigDecimal getInterestAmount() { return interestAmount; }
    public void setInterestAmount(BigDecimal interestAmount) { this.interestAmount = interestAmount; }

    public BigDecimal getFeeAmount() { return feeAmount; }
    public void setFeeAmount(BigDecimal feeAmount) { this.feeAmount = feeAmount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
