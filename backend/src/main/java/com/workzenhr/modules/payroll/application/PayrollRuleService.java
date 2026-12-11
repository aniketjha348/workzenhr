package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface PayrollRuleService {

    List<PayrollRuleResponse> listPayrollRules(String tenantId);

    PayrollRuleResponse createPayrollRule(String tenantId, String actorEmail, PayrollRuleCreateRequest request);

}
