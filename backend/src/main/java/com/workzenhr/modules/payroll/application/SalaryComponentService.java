package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface SalaryComponentService {

    List<SalaryComponentResponse> listSalaryComponentsForActor(String tenantId, String category);

    SalaryComponentResponse getSalaryComponentForActor(String tenantId, String componentId);

    SalaryComponentResponse createSalaryComponentForActor(String tenantId, String actorEmail, SalaryComponentCreateRequest request);

    SalaryComponentResponse updateSalaryComponentForActor(String tenantId, String actorEmail, String componentId, SalaryComponentPatchRequest request);

    SalaryComponentResponse deleteSalaryComponentForActor(String tenantId, String actorEmail, String componentId);

}
