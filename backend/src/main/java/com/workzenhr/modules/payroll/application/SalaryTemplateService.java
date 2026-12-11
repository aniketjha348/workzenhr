package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface SalaryTemplateService {

    List<SalaryTemplateResponse> listSalaryTemplatesForActor(String tenantId);

    SalaryTemplateResponse getSalaryTemplateForActor(String tenantId, String templateId);

    SalaryTemplateResponse createSalaryTemplateForActor(String tenantId, String actorEmail, SalaryTemplateCreateRequest request);

    SalaryTemplateResponse updateSalaryTemplateForActor(String tenantId, String actorEmail, String templateId, SalaryTemplatePatchRequest request);

    SalaryTemplateResponse deleteSalaryTemplateForActor(String tenantId, String actorEmail, String templateId);

}
