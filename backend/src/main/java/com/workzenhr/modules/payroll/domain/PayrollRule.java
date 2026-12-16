package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_rules", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "version"}))
public class PayrollRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "version")
    private Integer version;

    @Column(name = "name")
    private String name;

    @Column(name = "config", columnDefinition = "TEXT")
    private String config;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(name = "is_active")
    private Boolean isActive;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Tenant-side statutory acknowledgment (V43). Set once, by the tenant's
     * own statutory adviser, on the specific rule version they reviewed —
     * the vendor does not and cannot attest to the law. Immutable once set:
     * a correction is a new rule version (service answers 409 otherwise),
     * so history shows exactly which rates were signed and by whom.
     */
    @Column(name = "acknowledged_by_email")
    private String acknowledgedByEmail;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @Column(name = "acknowledged_authority")
    private String acknowledgedAuthority;

    @Column(name = "acknowledged_rule_ref")
    private String acknowledgedRuleRef;

    public PayrollRule() {
    }

    public PayrollRule(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getConfig() { return config; }
    public void setConfig(String config) { this.config = config; }

    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }

    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean isActive) { this.isActive = isActive; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getAcknowledgedByEmail() { return acknowledgedByEmail; }
    public void setAcknowledgedByEmail(String acknowledgedByEmail) { this.acknowledgedByEmail = acknowledgedByEmail; }

    public LocalDateTime getAcknowledgedAt() { return acknowledgedAt; }
    public void setAcknowledgedAt(LocalDateTime acknowledgedAt) { this.acknowledgedAt = acknowledgedAt; }

    public String getAcknowledgedAuthority() { return acknowledgedAuthority; }
    public void setAcknowledgedAuthority(String acknowledgedAuthority) { this.acknowledgedAuthority = acknowledgedAuthority; }

    public String getAcknowledgedRuleRef() { return acknowledgedRuleRef; }
    public void setAcknowledgedRuleRef(String acknowledgedRuleRef) { this.acknowledgedRuleRef = acknowledgedRuleRef; }

    /** Whether the tenant's statutory adviser has signed off this version. */
    public boolean isStatutorilyAcknowledged() {
        return acknowledgedAt != null;
    }
}
