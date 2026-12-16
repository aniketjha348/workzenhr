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
import java.time.OffsetDateTime;

/**
 * Contractor master profile (Wave R4; table {@code payroll_contractor} from
 * V22) — a SEPARATE table from {@code employee}: contractors are not
 * employees (no salary structure/leave/attendance), they are paid a flat
 * monthly rate with §393/194J TDS and optional EPF/ESI enrolment.
 *
 * <p>{@code tdsSection} values keep the §194J label (NONE / TECHNICAL_194J /
 * PROFESSIONAL_194J) while the current-law citation is Income-tax Act 2025
 * §393; {@code tdsRateOverride} is a fraction (0.05 = 5%), null = section
 * rate. {@code bankAccountNumber} is stored for disbursement but NEVER
 * exposed in API responses — {@code bankAccountLast4} is the derived display
 * fragment. {@code departmentId}/{@code designationId} are soft references
 * (unconstrained in V3 like the rest of that family); only the reporting
 * manager carries a composite FK to {@code employee}.</p>
 */
@Entity
@Table(name = "payroll_contractor",
        uniqueConstraints = @UniqueConstraint(name = "uq_payroll_contractor_tenant_code",
                columnNames = {"tenant_id", "contractor_code"}))
public class PayrollContractor {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "contractor_code")
    private String contractorCode;

    @Column(name = "name")
    private String name;

    @Column(name = "email")
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "pan")
    private String pan;

    /** Full account number — disbursement only, never serialised in responses. */
    @Column(name = "bank_account_number")
    private String bankAccountNumber;

    /** Derived last-4 display fragment of {@code bankAccountNumber}. */
    @Column(name = "bank_account_last4")
    private String bankAccountLast4;

    @Column(name = "bank_ifsc")
    private String bankIfsc;

    @Column(name = "bank_name")
    private String bankName;

    @Column(name = "pay_rate_monthly", precision = 14, scale = 2)
    private BigDecimal payRateMonthly;

    /** BANK_TRANSFER | CASH | CHEQUE | MANUAL. */
    @Column(name = "payment_method")
    private String paymentMethod;

    /** NONE | TECHNICAL_194J | PROFESSIONAL_194J (§393 in current law). */
    @Column(name = "tds_section")
    private String tdsSection;

    /** Fraction override (0.05 = 5%); null = section rate. */
    @Column(name = "tds_rate_override", precision = 14, scale = 4)
    private BigDecimal tdsRateOverride;

    @Column(name = "epf_enabled")
    private Boolean epfEnabled;

    @Column(name = "esi_enabled")
    private Boolean esiEnabled;

    @Column(name = "uan")
    private String uan;

    @Column(name = "esi_number")
    private String esiNumber;

    /** Soft reference (see class javadoc). */
    @Column(name = "department_id")
    private String departmentId;

    /** Soft reference (see class javadoc). */
    @Column(name = "designation_id")
    private String designationId;

    /** Reporting manager; composite FK to employee(tenant_id, id) in V22. */
    @Column(name = "manager_employee_id")
    private String managerEmployeeId;

    @Column(name = "contract_start")
    private LocalDate contractStart;

    @Column(name = "contract_end")
    private LocalDate contractEnd;

    /** ACTIVE | ENDED. */
    @Column(name = "status")
    private String status;

    /** Stored only in this slice — contractor portal access is deferred. */
    @Column(name = "portal_email")
    private String portalEmail;

    /**
     * SHA-256 hex digest (64 chars) of the contractor portal token (V25);
     * the raw token is returned exactly once at mint/rotate time and never
     * persisted. Null = no portal token minted yet. Never serialised in
     * {@code ContractorResponse}.
     */
    @Column(name = "portal_token_hash")
    private String portalTokenHash;

    /**
     * Instant the current portal token expires (V30, {@code timestamptz});
     * set to mint-time + {@code PORTAL_TOKEN_TTL_DAYS} (90 days) on every
     * mint/rotate. NULL = never expires — the legacy state of every token
     * minted before V30, which keeps working until rotated. Never
     * serialised as a secret (it is not one); {@code ContractorResponse}
     * exposes it so HR can see when a rotation is due.
     */
    @Column(name = "portal_token_expires_at")
    private OffsetDateTime portalTokenExpiresAt;

    /**
     * BCrypt hash (auth {@code PasswordHasher}, strength 12) of the
     * contractor portal password (V35, Wave W3); HR sets it via
     * {@code POST /contractors/{id}/portal-password}. The plaintext is
     * never persisted. NULL = no portal password set (password login
     * refuses with the generic 403; portal-token login unaffected).
     * Independent of the portal token: token rotation never clears or
     * changes it, and setting it never burns the token. Never
     * serialised in any response (the set-password response carries
     * only {@code portalPasswordSetAt}).
     */
    @Column(name = "portal_password_hash")
    private String portalPasswordHash;

    /**
     * Instant HR last set the portal password (V35, {@code timestamptz});
     * NULL iff {@link #portalPasswordHash} is NULL. Audit/display only —
     * never a credential, and password expiry/ageing is not enforced in
     * this slice. Exposed via the set-password response, never as a secret.
     */
    @Column(name = "portal_password_set_at")
    private OffsetDateTime portalPasswordSetAt;

    /**
     * Source employee this contractor was created FROM (V32, Wave U3
     * internal People-sync-lite create); NULL for contractors created
     * directly. Composite FK to {@code employee(tenant_id, id)} in V32
     * (the {@code managerEmployeeId} precedent). The service allows at
     * most one non-ENDED contractor per source employee (409 guard +
     * V32 partial unique backstop); an ENDED predecessor does not block
     * a fresh engagement. Exposed in {@code ContractorResponse} so HR
     * can see the provenance link.
     */
    @Column(name = "source_employee_id")
    private String sourceEmployeeId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public PayrollContractor() {
    }

    public PayrollContractor(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getContractorCode() { return contractorCode; }
    public void setContractorCode(String contractorCode) { this.contractorCode = contractorCode; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getPan() { return pan; }
    public void setPan(String pan) { this.pan = pan; }

    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }

    public String getBankAccountLast4() { return bankAccountLast4; }
    public void setBankAccountLast4(String bankAccountLast4) { this.bankAccountLast4 = bankAccountLast4; }

    public String getBankIfsc() { return bankIfsc; }
    public void setBankIfsc(String bankIfsc) { this.bankIfsc = bankIfsc; }

    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }

    public BigDecimal getPayRateMonthly() { return payRateMonthly; }
    public void setPayRateMonthly(BigDecimal payRateMonthly) { this.payRateMonthly = payRateMonthly; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getTdsSection() { return tdsSection; }
    public void setTdsSection(String tdsSection) { this.tdsSection = tdsSection; }

    public BigDecimal getTdsRateOverride() { return tdsRateOverride; }
    public void setTdsRateOverride(BigDecimal tdsRateOverride) { this.tdsRateOverride = tdsRateOverride; }

    public Boolean getEpfEnabled() { return epfEnabled; }
    public void setEpfEnabled(Boolean epfEnabled) { this.epfEnabled = epfEnabled; }

    public Boolean getEsiEnabled() { return esiEnabled; }
    public void setEsiEnabled(Boolean esiEnabled) { this.esiEnabled = esiEnabled; }

    public String getUan() { return uan; }
    public void setUan(String uan) { this.uan = uan; }

    public String getEsiNumber() { return esiNumber; }
    public void setEsiNumber(String esiNumber) { this.esiNumber = esiNumber; }

    public String getDepartmentId() { return departmentId; }
    public void setDepartmentId(String departmentId) { this.departmentId = departmentId; }

    public String getDesignationId() { return designationId; }
    public void setDesignationId(String designationId) { this.designationId = designationId; }

    public String getManagerEmployeeId() { return managerEmployeeId; }
    public void setManagerEmployeeId(String managerEmployeeId) { this.managerEmployeeId = managerEmployeeId; }

    public LocalDate getContractStart() { return contractStart; }
    public void setContractStart(LocalDate contractStart) { this.contractStart = contractStart; }

    public LocalDate getContractEnd() { return contractEnd; }
    public void setContractEnd(LocalDate contractEnd) { this.contractEnd = contractEnd; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPortalEmail() { return portalEmail; }
    public void setPortalEmail(String portalEmail) { this.portalEmail = portalEmail; }

    public String getPortalTokenHash() { return portalTokenHash; }
    public void setPortalTokenHash(String portalTokenHash) { this.portalTokenHash = portalTokenHash; }

    public OffsetDateTime getPortalTokenExpiresAt() { return portalTokenExpiresAt; }
    public void setPortalTokenExpiresAt(OffsetDateTime portalTokenExpiresAt) { this.portalTokenExpiresAt = portalTokenExpiresAt; }

    public String getPortalPasswordHash() { return portalPasswordHash; }
    public void setPortalPasswordHash(String portalPasswordHash) { this.portalPasswordHash = portalPasswordHash; }

    public OffsetDateTime getPortalPasswordSetAt() { return portalPasswordSetAt; }
    public void setPortalPasswordSetAt(OffsetDateTime portalPasswordSetAt) { this.portalPasswordSetAt = portalPasswordSetAt; }

    public String getSourceEmployeeId() { return sourceEmployeeId; }
    public void setSourceEmployeeId(String sourceEmployeeId) { this.sourceEmployeeId = sourceEmployeeId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
