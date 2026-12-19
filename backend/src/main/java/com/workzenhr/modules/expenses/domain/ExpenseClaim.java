package com.workzenhr.modules.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Expense claim / reimbursement workflow row.
 *
 * <p>Port of Prisma {@code ExpenseClaim} (schema.prisma, no {@code @@map}, so the
 * table name below is the snake_case derivation {@code expense_claim}; align the
 * migration with the live Postgres table name if it differs). The Prisma
 * {@code employee} relation is deliberately kept as a scalar
 * {@code employeeId} column: the Employee aggregate lives in another module and
 * must not be imported here. Employee name/code for the DTO are resolved by the
 * future service implementation through a cross-module contract (see
 * {@code docs/modules/expenses.md}).
 *
 * <p>{@code category} and {@code status} stay plain {@link String} columns,
 * exactly as in Prisma: categories are
 * {@code TRAVEL | LOCAL_TRAVEL | FOOD | STATIONERY | TRAINING | TEAM | OTHER}
 * (default {@code OTHER}) and statuses are
 * {@code DRAFT | SUBMITTED | APPROVED | REJECTED | REIMBURSED}
 * (default {@code DRAFT}).
 */
@Entity
@Table(
        name = "expense_claim",
        indexes = {
                @Index(name = "idx_expense_claim_tenant_status", columnList = "tenant_id, status"),
                @Index(name = "idx_expense_claim_tenant_employee", columnList = "tenant_id, employee_id")
        })
public class ExpenseClaim {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_SUBMITTED = "SUBMITTED";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_REIMBURSED = "REIMBURSED";

    public static final String CATEGORY_OTHER = "OTHER";

    /** Canonical category order shared by validation, policies and the UI. */
    public static final java.util.List<String> CATEGORIES = java.util.List.of(
            "TRAVEL", "LOCAL_TRAVEL", "FOOD", "STATIONERY", "TRAINING", "TEAM", "OTHER");

    /** Prisma id is {@code String @id @default(cuid())}. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "employee_id", nullable = false)
    private String employeeId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "category", nullable = false)
    private String category = CATEGORY_OTHER;

    /** Calendar date stored as {@code YYYY-MM-DD} string, as in Prisma {@code String}. */
    @Column(name = "expense_date", nullable = false, length = 10)
    private String expenseDate;

    /** Prisma {@code Decimal @db.Decimal(14, 2)}. */
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "receipt_name", length = 200)
    private String receiptName;

    /** Object-storage key of the uploaded receipt (null when only a name was typed). */
    @Column(name = "receipt_key", length = 512)
    private String receiptKey;

    /** Sniffed media type of the stored receipt (never the client-claimed one). */
    @Column(name = "receipt_mime", length = 128)
    private String receiptMime;

    @Column(name = "receipt_size")
    private Long receiptSize;

    @Column(name = "status", nullable = false)
    private String status = STATUS_DRAFT;

    /** First time the claim entered the workflow (submit / create-as-submitted). */
    @Column(name = "submitted_at")
    private Instant submittedAt;

    /** Finance hand-off: reimburse through the payroll run instead of a direct payout. */
    @Column(name = "include_in_payroll", nullable = false)
    private boolean includeInPayroll;

    /** Payroll month ({@code YYYY-MM}) the reimbursement belongs to, when payroll-included. */
    @Column(name = "payroll_month", length = 7)
    private String payrollMonth;

    @Column(name = "approver_email")
    private String approverEmail;

    @Column(name = "review_note", length = 300)
    private String reviewNote;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "reimbursed_at")
    private Instant reimbursedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public ExpenseClaim() {
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getExpenseDate() {
        return expenseDate;
    }

    public void setExpenseDate(String expenseDate) {
        this.expenseDate = expenseDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getReceiptName() {
        return receiptName;
    }

    public void setReceiptName(String receiptName) {
        this.receiptName = receiptName;
    }

    public String getReceiptKey() {
        return receiptKey;
    }

    public void setReceiptKey(String receiptKey) {
        this.receiptKey = receiptKey;
    }

    public String getReceiptMime() {
        return receiptMime;
    }

    public void setReceiptMime(String receiptMime) {
        this.receiptMime = receiptMime;
    }

    public Long getReceiptSize() {
        return receiptSize;
    }

    public void setReceiptSize(Long receiptSize) {
        this.receiptSize = receiptSize;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public boolean isIncludeInPayroll() {
        return includeInPayroll;
    }

    public void setIncludeInPayroll(boolean includeInPayroll) {
        this.includeInPayroll = includeInPayroll;
    }

    public String getPayrollMonth() {
        return payrollMonth;
    }

    public void setPayrollMonth(String payrollMonth) {
        this.payrollMonth = payrollMonth;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getApproverEmail() {
        return approverEmail;
    }

    public void setApproverEmail(String approverEmail) {
        this.approverEmail = approverEmail;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public Instant getReimbursedAt() {
        return reimbursedAt;
    }

    public void setReimbursedAt(Instant reimbursedAt) {
        this.reimbursedAt = reimbursedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
