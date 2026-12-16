package com.workzenhr.modules.payroll.application;

import java.util.List;

/** Pay-group master data (Wave R1; controller gates: read_all read, process write). */
public interface PayrollPayGroupService {

    List<PayrollPayGroupResponse> listPayGroups(String tenantId);

    PayrollPayGroupResponse getPayGroup(String tenantId, String payGroupId);

    PayrollPayGroupResponse createPayGroup(String tenantId, String actorEmail,
                                           PayrollPayGroupCreateRequest request);

    PayrollPayGroupResponse updatePayGroup(String tenantId, String actorEmail, String payGroupId,
                                           PayrollPayGroupPatchRequest request);

    PayrollPayGroupResponse deletePayGroup(String tenantId, String actorEmail, String payGroupId);
}
