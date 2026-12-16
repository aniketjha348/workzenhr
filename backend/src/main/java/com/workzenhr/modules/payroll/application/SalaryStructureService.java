package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface SalaryStructureService {

    List<SalaryStructureResponse> listSalaryStructures(String tenantId, String employeeId);

    SalaryStructureResponse createSalaryStructure(String tenantId, String actorEmail, SalaryStructureCreateRequest request);

}
