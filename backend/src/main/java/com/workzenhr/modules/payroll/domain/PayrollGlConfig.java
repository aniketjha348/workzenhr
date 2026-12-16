package com.workzenhr.modules.payroll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Tenant-level payroll GL configuration (slice T10; table
 * {@code payroll_gl_config} from V29). One row per tenant —
 * {@code tenant_id} is the primary key, so the PUT endpoint upserts on it.
 *
 * <p>{@code clearingAccountCode}/{@code clearingAccountName} override the
 * builder's net-pay clearing default ({@code SALARY_PAYABLE_NET} /
 * "Salary payable (net)") on generated journals; a null name falls back to
 * the builder chart name for the code (else the code itself).
 * {@code accrualDefault} picks the journal basis when generation is
 * requested without an explicit timing (true = ACCRUAL, false = CASH);
 * the mark-paid hook always posts CASH via the legacy overload.
 * No JPA associations (house style: tenant-scoped plain columns).
 */
@Entity
@Table(name = "payroll_gl_config")
public class PayrollGlConfig {

    @Id
    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "clearing_account_code")
    private String clearingAccountCode;

    @Column(name = "clearing_account_name")
    private String clearingAccountName;

    @Column(name = "accrual_default")
    private Boolean accrualDefault;

    public PayrollGlConfig() {
    }

    public PayrollGlConfig(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getClearingAccountCode() { return clearingAccountCode; }
    public void setClearingAccountCode(String clearingAccountCode) { this.clearingAccountCode = clearingAccountCode; }

    public String getClearingAccountName() { return clearingAccountName; }
    public void setClearingAccountName(String clearingAccountName) { this.clearingAccountName = clearingAccountName; }

    public Boolean getAccrualDefault() { return accrualDefault; }
    public void setAccrualDefault(Boolean accrualDefault) { this.accrualDefault = accrualDefault; }
}
