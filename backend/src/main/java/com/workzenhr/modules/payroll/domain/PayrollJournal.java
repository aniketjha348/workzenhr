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
 * Posted payroll GL journal header (Zoho Y13 slice R3; table
 * {@code payroll_journal} from V21).
 *
 * <p>One <b>original</b> journal per payroll run plus at most one accrual
 * reversal of it (V31 relaxes the V21 {@code (tenant_id, payroll_run_id)}
 * unique into two partial uniques — originals and reversals; see
 * {@code reversesJournalId}): regeneration deletes the original AND its
 * reversal (reversal first — its composite FK points at the original)
 * inside the generating transaction and writes a fresh POSTED journal,
 * mirroring the arrears delete-then-regenerate precedent.
 * {@code journalDate} follows
 * {@code timing} (V29, slice T10): CASH = the run's paid date when stamped,
 * otherwise the generation date; ACCRUAL = last day of the run period
 * month. Totals always balance: the builder throws
 * on any imbalance before persistence and V21 CHECKs
 * {@code total_debit = total_credit} as a backstop. No JPA association to
 * {@link PayrollRun} (house style: composite-FK ids only).
 */
@Entity
@Table(name = "payroll_journal")
public class PayrollJournal {

    /** Only status written in v1 (see V21 CHECK). */
    public static final String STATUS_POSTED = "POSTED";

    /** Cash-basis timing (V29 CHECK): dated at paidAt. Pre-V29 journals read this via the column DEFAULT. */
    public static final String TIMING_CASH = "CASH";
    /** Accrual-basis timing (V29 CHECK): dated at period-month end. */
    public static final String TIMING_ACCRUAL = "ACCRUAL";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "payroll_run_id")
    private String payrollRunId;

    @Column(name = "journal_date")
    private LocalDate journalDate;

    @Column(name = "narration")
    private String narration;

    @Column(name = "total_debit", precision = 14, scale = 2)
    private BigDecimal totalDebit;

    @Column(name = "total_credit", precision = 14, scale = 2)
    private BigDecimal totalCredit;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "status")
    private String status;

    /** V29 posting basis: CASH | ACCRUAL (see {@link #TIMING_CASH}). */
    @Column(name = "timing")
    private String timing = TIMING_CASH;

    /**
     * V31 (slice U2): when non-null, this header is the accrual reversal of
     * the original journal with this id (same tenant; composite FK
     * {@code (tenant_id, reverses_journal_id) -> payroll_journal
     * (tenant_id, id)}). Null = an original journal (the only kind
     * {@code getJournalForRun} returns). At most one reversal per original
     * (V31 partial unique on {@code (tenant_id, reverses_journal_id)}).
     */
    @Column(name = "reverses_journal_id")
    private String reversesJournalId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public PayrollJournal() {
    }

    public PayrollJournal(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getPayrollRunId() { return payrollRunId; }
    public void setPayrollRunId(String payrollRunId) { this.payrollRunId = payrollRunId; }

    public LocalDate getJournalDate() { return journalDate; }
    public void setJournalDate(LocalDate journalDate) { this.journalDate = journalDate; }

    public String getNarration() { return narration; }
    public void setNarration(String narration) { this.narration = narration; }

    public BigDecimal getTotalDebit() { return totalDebit; }
    public void setTotalDebit(BigDecimal totalDebit) { this.totalDebit = totalDebit; }

    public BigDecimal getTotalCredit() { return totalCredit; }
    public void setTotalCredit(BigDecimal totalCredit) { this.totalCredit = totalCredit; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getTiming() { return timing; }
    public void setTiming(String timing) { this.timing = timing; }

    public String getReversesJournalId() { return reversesJournalId; }
    public void setReversesJournalId(String reversesJournalId) { this.reversesJournalId = reversesJournalId; }

    /** Derived (not persisted): true when this header reverses an accrual original. */
    public boolean isReversal() { return reversesJournalId != null; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
