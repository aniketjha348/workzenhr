package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Employee profile change requests (issue #108): ESS proposes edits to
 * self-maintained fields, HR approves or rejects. Strictly self-scoped for
 * ESS (the caller's own employee id from the session, never a client id);
 * HR reads/deletes only inside its tenant with {@code employees:read/write}.
 * Requests route through the approvals engine when the tenant has an
 * EMPLOYEE_PROFILE workflow; the employees service still owns the final
 * write-back, so a request is never applied without an explicit HR decision.
 */
public interface ProfileChangeRequestService {

    List<ProfileChangeRequestDTO> listOwn(EmployeeActorContext ctx);

    ProfileChangeRequestDTO createOwn(EmployeeActorContext ctx, ProfileChangeRequestCreate request);

    ProfileChangeRequestDTO cancelOwn(EmployeeActorContext ctx, String id);

    List<ProfileChangeRequestDTO> listForEmployee(EmployeeActorContext ctx, String employeeId);

    ProfileChangeRequestDTO decide(EmployeeActorContext ctx, String employeeId, String id,
                                   ProfileChangeDecisionRequest request);
}
