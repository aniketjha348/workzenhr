package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_salary_components")
public class SalaryComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id; // Prisma cuid

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "component_key")
    private String key;

    @Column(name = "name")
    private String name;

    @Column(name = "category")
    private String category;

    @Column(name = "is_taxable")
    private Boolean isTaxable;

    @Column(name = "in_pf_wage")
    private Boolean inPfWage;

    @Column(name = "in_esi_wage")
    private Boolean inEsiWage;

    @Column(name = "in_bonus_wage")
    private Boolean inBonusWage;

    @Column(name = "default_kind")
    private String defaultKind;

    @Column(name = "sort_order")
    private Integer sortOrder;

    /** V21 GL mapping: expense account code for this component's journal lines; null = builder default. */
    @Column(name = "gl_expense_account")
    private String glExpenseAccount;

    /** V21 GL mapping: liability account code for this component's journal lines; null = builder default. */
    @Column(name = "gl_liability_account")
    private String glLiabilityAccount;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public SalaryComponent() {
    }

    public SalaryComponent(String id) {
        this.id = id;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public Boolean getIsTaxable() { return isTaxable; }
    public void setIsTaxable(Boolean isTaxable) { this.isTaxable = isTaxable; }

    public Boolean getInPfWage() { return inPfWage; }
    public void setInPfWage(Boolean inPfWage) { this.inPfWage = inPfWage; }

    public Boolean getInEsiWage() { return inEsiWage; }
    public void setInEsiWage(Boolean inEsiWage) { this.inEsiWage = inEsiWage; }

    public Boolean getInBonusWage() { return inBonusWage; }
    public void setInBonusWage(Boolean inBonusWage) { this.inBonusWage = inBonusWage; }

    public String getDefaultKind() { return defaultKind; }
    public void setDefaultKind(String defaultKind) { this.defaultKind = defaultKind; }

    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }

    public String getGlExpenseAccount() { return glExpenseAccount; }
    public void setGlExpenseAccount(String glExpenseAccount) { this.glExpenseAccount = glExpenseAccount; }

    public String getGlLiabilityAccount() { return glLiabilityAccount; }
    public void setGlLiabilityAccount(String glLiabilityAccount) { this.glLiabilityAccount = glLiabilityAccount; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime deletedAt) { this.deletedAt = deletedAt; }
}
