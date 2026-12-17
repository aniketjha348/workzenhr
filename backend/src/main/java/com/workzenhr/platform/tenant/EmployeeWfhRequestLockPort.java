package com.workzenhr.platform.tenant;

/**
 * Transaction-scoped employee row lock used to serialize employee-owned
 * allowance reservations across modules. The implementation must lock the
 * live employee row using the tenant and employee identifiers supplied by
 * the authenticated context. Call only inside the caller's transaction.
 */
public interface EmployeeWfhRequestLockPort {

    /**
     * Acquires a database write lock on the live employee row for the duration
     * of the current transaction. Returns false if the tenant-owned employee
     * no longer exists.
     */
    boolean lockEmployeeForWfhRequest(String tenantId, String employeeId);
}
