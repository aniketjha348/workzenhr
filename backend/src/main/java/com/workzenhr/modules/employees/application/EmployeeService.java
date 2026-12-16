package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Employee directory/detail/create/patch/options — port of
 * employee-query/create/update.service.server.ts. All reads are
 * tenant-scoped (cross-tenant id = not found) and filter
 * soft-deleted rows; salary/bank/PAN fields are gated by
 * {@code employees:read_salary} in the implementation.
 *
 * <p>V15 additions: {@link #rehireEmployee} creates a new employment record
 * for an EXITED source (linked via previousEmploymentId; the source record
 * is never restored), and {@link #listEmployeeHistory} returns the
 * effective-dated field-change rows captured by patchEmployee.
 */
public interface EmployeeService {

    /** GET /employees — paginated directory; EXITED included unless status filters them out. */
    EmployeeListResponse listEmployees(EmployeeActorContext ctx, EmployeeListQuery query);

    /** GET /employees/[id] — full profile incl. events/documents/balances/salary history. */
    EmployeeDetailResponse getEmployeeDetail(EmployeeActorContext ctx, String id);

    /** POST /employees — create with auto employeeCode (EMP-00XX per tenant). EXITED/probation start-status rules apply. */
    EmployeeDTO createEmployee(EmployeeActorContext ctx, EmployeeCreateRequest request);

    /**
     * PATCH /employees/[id] — partial update; writes EmployeeEvents for
     * status/reporting/salary changes and effective-dated history rows for
     * department/designation/manager/location/status changes (V15).
     */
    EmployeeDTO patchEmployee(EmployeeActorContext ctx, String id, EmployeePatchRequest request);

    /** GET /employees/options — cheap searchable picker rows (salary-free, not page-capped at 100). */
    EmployeeOptionsResponse listEmployeeOptions(EmployeeActorContext ctx, EmployeeOptionsQuery query);

    /**
     * POST /employees/[id]/rehire (V15) — new record copying identity fields
     * from the EXITED source with previousEmploymentId set. Joining date is
     * required; department/designation/manager/location/type/email/login
     * override the copy when present. Seat limit enforced like create.
     */
    EmployeeDTO rehireEmployee(EmployeeActorContext ctx, String sourceEmployeeId, RehireRequest request);

    /** GET /employees/[id]/history (V15) — effective-dated field changes, newest first. */
    List<EmployeeHistoryDTO> listEmployeeHistory(EmployeeActorContext ctx, String employeeId);
}
