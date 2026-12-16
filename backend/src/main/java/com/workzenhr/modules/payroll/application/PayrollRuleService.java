package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface PayrollRuleService {

    List<PayrollRuleResponse> listPayrollRules(String tenantId);

    PayrollRuleResponse createPayrollRule(String tenantId, String actorEmail, PayrollRuleCreateRequest request);

    /**
     * Records the tenant's own statutory sign-off on one rule version (V43).
     *
     * @throws com.workzenhr.common.BusinessException 404 for an unknown
     *     version, 403 when {@code actorRole} is not OWNER (sign-off is a
     *     governance act, not a payroll-operator act), 409 when the version is
     *     already acknowledged — a different sign-off must be published as a
     *     new version so history stays immutable
     */
    PayrollRuleResponse acknowledgePayrollRule(String tenantId, String actorEmail, String actorRole,
                                               Integer version, PayrollRuleAcknowledgeRequest request);
}
