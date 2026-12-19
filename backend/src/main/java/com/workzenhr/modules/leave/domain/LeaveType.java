package com.workzenhr.modules.leave.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of Prisma {@code LeaveType} (schema.prisma models LeaveType, no
 * {@code @@map} -&gt; snake_case table/column names).
 * {@code id} is Prisma {@code String @id @default(cuid())}: kept as String;
 * Hibernate UUID generation only shapes newly generated ids.
 * {@code @@unique([tenantId, name])} carried over.
 */
@Entity
@Table(name = "leave_type",
        uniqueConstraints = @UniqueConstraint(name = "uq_leave_type_tenant_name",
                columnNames = {"tenant_id", "name"}))
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "code")
    private String code;

    @Column(name = "annual_quota", nullable = false)
    private Integer annualQuota = 12;

    @Column(name = "is_paid", nullable = false)
    private Boolean isPaid = true;

    @Column(name = "requires_approval", nullable = false)
    private Boolean requiresApproval = true;

    @Column(name = "carry_forward", nullable = false)
    private Boolean carryForward = false;

    /** Max days carried into the next year; null = uncapped. */
    @Column(name = "carry_forward_cap")
    private Integer carryForwardCap;

    /** UPFRONT | MONTHLY | ANNIVERSARY (plain string, validator-enum in TS). */
    @Column(name = "accrual_model", nullable = false)
    private String accrualModel = "UPFRONT";

    /** Days credited per accrual period (fractional, e.g. 1.5/month). */
    @Column(name = "accrual_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal accrualAmount = BigDecimal.ZERO;

    /** Max accrued in a cycle; null = uncapped. */
    @Column(name = "accrual_ceiling", precision = 14, scale = 2)
    private BigDecimal accrualCeiling;

    @Column(name = "color_key", nullable = false)
    private String colorKey = "emerald";

    @Column(name = "description", columnDefinition = "text")
    private String description;

    /**
     * Canonical eligibility JSON (V16), validated on create/patch by
     * {@code LeaveEligibilityPolicy}: departmentIds / designationIds /
     * locationIds / employmentTypes arrays (empty/absent = unrestricted),
     * minTenureMonths, probationEligible, effectiveFrom (YYYY-MM-DD).
     * Null = unrestricted for every employee.
     */
    @Column(name = "eligibility_json", columnDefinition = "text")
    private String eligibilityJson;

    /**
     * NONE (default, pre-V16 behaviour) | INCLUDE_WEEKENDS | INCLUDE_HOLIDAYS |
     * INCLUDE_BOTH — whether weekly-off / holiday days sandwiched between
     * working leave days count as leave days.
     */
    @Column(name = "sandwich_policy", nullable = false)
    private String sandwichPolicy = "NONE";

    /** Max includable sandwiched days per consecutive run; null = uncapped. */
    @Column(name = "sandwich_max_days")
    private Integer sandwichMaxDays;

    /** Opt-in encashment for this type (preview in balance response; no payout here). */
    @Column(name = "encashment_eligible", nullable = false)
    private Boolean encashmentEligible = false;

    /** Balance that must remain after encashment (retained-minimum semantics); null = 0. */
    @Column(name = "encashment_min_balance_days", precision = 14, scale = 2)
    private BigDecimal encashmentMinBalanceDays;

    /** Cap on encashable days per balance row; null = uncapped. */
    @Column(name = "encashment_max_days", precision = 14, scale = 2)
    private BigDecimal encashmentMaxDays;

    /**
     * Months after the leave-year start that unused carry-forward expires;
     * null = carry-forward never expires. Expiry job writes EXPIRED ledger
     * entries and balance computation subtracts them.
     */
    @Column(name = "carry_forward_expiry_months")
    private Integer carryForwardExpiryMonths;

    /** True = paid requests may exceed the allowance (balance may go negative). */
    @Column(name = "allow_negative_balance", nullable = false)
    private Boolean allowNegativeBalance = false;

    /**
     * Reserved (V16): Zoho-style future-accrual-adjusted exceed behaviour is
     * NOT enforced yet — the flag is persisted/configurable but request
     * validation still blocks unless {@link #allowNegativeBalance}. Documented
     * deferral, not a silent no-op.
     */
    @Column(name = "future_accrual_adjust", nullable = false)
    private Boolean futureAccrualAdjust = false;

    /**
     * V64: requests longer than this many counted days must carry a
     * supporting-document reference ({@code LeaveRequest.documentNote}).
     * Null = no document rule.
     */
    @Column(name = "document_required_after_days")
    private Integer documentRequiredAfterDays;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @OneToMany(mappedBy = "leaveType")
    private List<LeaveRequest> requests = new ArrayList<>();

    @OneToMany(mappedBy = "leaveType")
    private List<LeaveBalance> balances = new ArrayList<>();

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Integer getAnnualQuota() {
        return annualQuota;
    }

    public void setAnnualQuota(Integer annualQuota) {
        this.annualQuota = annualQuota;
    }

    public Boolean getIsPaid() {
        return isPaid;
    }

    public void setIsPaid(Boolean isPaid) {
        this.isPaid = isPaid;
    }

    public Boolean getRequiresApproval() {
        return requiresApproval;
    }

    public void setRequiresApproval(Boolean requiresApproval) {
        this.requiresApproval = requiresApproval;
    }

    public Boolean getCarryForward() {
        return carryForward;
    }

    public void setCarryForward(Boolean carryForward) {
        this.carryForward = carryForward;
    }

    public Integer getCarryForwardCap() {
        return carryForwardCap;
    }

    public void setCarryForwardCap(Integer carryForwardCap) {
        this.carryForwardCap = carryForwardCap;
    }

    public String getAccrualModel() {
        return accrualModel;
    }

    public void setAccrualModel(String accrualModel) {
        this.accrualModel = accrualModel;
    }

    public BigDecimal getAccrualAmount() {
        return accrualAmount;
    }

    public void setAccrualAmount(BigDecimal accrualAmount) {
        this.accrualAmount = accrualAmount;
    }

    public BigDecimal getAccrualCeiling() {
        return accrualCeiling;
    }

    public void setAccrualCeiling(BigDecimal accrualCeiling) {
        this.accrualCeiling = accrualCeiling;
    }

    public String getColorKey() {
        return colorKey;
    }

    public void setColorKey(String colorKey) {
        this.colorKey = colorKey;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getEligibilityJson() {
        return eligibilityJson;
    }

    public void setEligibilityJson(String eligibilityJson) {
        this.eligibilityJson = eligibilityJson;
    }

    public String getSandwichPolicy() {
        return sandwichPolicy;
    }

    public void setSandwichPolicy(String sandwichPolicy) {
        this.sandwichPolicy = sandwichPolicy;
    }

    public Integer getSandwichMaxDays() {
        return sandwichMaxDays;
    }

    public void setSandwichMaxDays(Integer sandwichMaxDays) {
        this.sandwichMaxDays = sandwichMaxDays;
    }

    public Boolean getEncashmentEligible() {
        return encashmentEligible;
    }

    public void setEncashmentEligible(Boolean encashmentEligible) {
        this.encashmentEligible = encashmentEligible;
    }

    public BigDecimal getEncashmentMinBalanceDays() {
        return encashmentMinBalanceDays;
    }

    public void setEncashmentMinBalanceDays(BigDecimal encashmentMinBalanceDays) {
        this.encashmentMinBalanceDays = encashmentMinBalanceDays;
    }

    public BigDecimal getEncashmentMaxDays() {
        return encashmentMaxDays;
    }

    public void setEncashmentMaxDays(BigDecimal encashmentMaxDays) {
        this.encashmentMaxDays = encashmentMaxDays;
    }

    public Integer getCarryForwardExpiryMonths() {
        return carryForwardExpiryMonths;
    }

    public void setCarryForwardExpiryMonths(Integer carryForwardExpiryMonths) {
        this.carryForwardExpiryMonths = carryForwardExpiryMonths;
    }

    public Boolean getAllowNegativeBalance() {
        return allowNegativeBalance;
    }

    public void setAllowNegativeBalance(Boolean allowNegativeBalance) {
        this.allowNegativeBalance = allowNegativeBalance;
    }

    public Boolean getFutureAccrualAdjust() {
        return futureAccrualAdjust;
    }

    public void setFutureAccrualAdjust(Boolean futureAccrualAdjust) {
        this.futureAccrualAdjust = futureAccrualAdjust;
    }

    public Integer getDocumentRequiredAfterDays() {
        return documentRequiredAfterDays;
    }

    public void setDocumentRequiredAfterDays(Integer documentRequiredAfterDays) {
        this.documentRequiredAfterDays = documentRequiredAfterDays;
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

    public List<LeaveRequest> getRequests() {
        return requests;
    }

    public void setRequests(List<LeaveRequest> requests) {
        this.requests = requests;
    }

    public List<LeaveBalance> getBalances() {
        return balances;
    }

    public void setBalances(List<LeaveBalance> balances) {
        this.balances = balances;
    }
}
