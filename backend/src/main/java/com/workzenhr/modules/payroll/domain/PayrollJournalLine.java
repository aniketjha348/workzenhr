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
 * One double-entry line of a {@link PayrollJournal} (table
 * {@code payroll_journal_line} from V21).
 *
 * <p>Exactly one of {@code debit}/{@code credit} is non-zero (V21 CHECK).
 * {@code employeeId} is {@code null} for run-level total lines (the v1
 * default) and set per employee when the journal was generated at employee
 * level. {@code componentKey} is the canonical (upper-case) salary-component
 * or statutory-bucket key the line was derived from, and {@code null} only
 * for the net-pay clearing line. {@code accountCode} is authoritative;
 * {@code accountName} is a denormalised display label (builder default chart
 * name, or the component name for tenant-mapped accounts).
 */
@Entity
@Table(name = "payroll_journal_line")
public class PayrollJournalLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "journal_id")
    private String journalId;

    @Column(name = "account_code")
    private String accountCode;

    @Column(name = "account_name")
    private String accountName;

    @Column(name = "debit", precision = 14, scale = 2)
    private BigDecimal debit;

    @Column(name = "credit", precision = 14, scale = 2)
    private BigDecimal credit;

    /** Canonical upper-case component/bucket key; null for the net clearing line. */
    @Column(name = "component_key")
    private String componentKey;

    /** Null = run-level total line; set only on employee-level journals. */
    @Column(name = "employee_id")
    private String employeeId;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public PayrollJournalLine() {
    }

    public PayrollJournalLine(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getJournalId() { return journalId; }
    public void setJournalId(String journalId) { this.journalId = journalId; }

    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String accountCode) { this.accountCode = accountCode; }

    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName; }

    public BigDecimal getDebit() { return debit; }
    public void setDebit(BigDecimal debit) { this.debit = debit; }

    public BigDecimal getCredit() { return credit; }
    public void setCredit(BigDecimal credit) { this.credit = credit; }

    public String getComponentKey() { return componentKey; }
    public void setComponentKey(String componentKey) { this.componentKey = componentKey; }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }

    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
