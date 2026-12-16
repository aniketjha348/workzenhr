package com.workzenhr.modules.leave.application;

import java.util.Collection;
import java.util.Map;

/**
 * Read path for {@link LeaveEmployeeFacts} inside the leave module.
 * Employees-owned data is read through a tenant-scoped SQL read-model
 * (implementation in leave infrastructure, reports-module precedent) —
 * the leave module never imports the employees module (ArchUnit).
 * Unknown/deleted/cross-tenant ids are simply absent from the result.
 */
public interface LeaveEmployeeFactsReader {

    Map<String, LeaveEmployeeFacts> findByIds(String tenantId, Collection<String> employeeIds);
}
