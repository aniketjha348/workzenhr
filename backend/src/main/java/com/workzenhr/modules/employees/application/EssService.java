package com.workzenhr.modules.employees.application;

/**
 * Employee self-service workspace — port of ess/route.ts (interface only, no
 * impl; the TS route inlines Prisma reads across attendance/leave/payroll/
 * communications/holidays, so the implementation must aggregate those modules'
 * data by tenant+employee id without importing them here — see MODULE.md TODOs).
 * Strictly self-scoped: uses {@code ctx.employeeId()}, never a client-supplied id.
 */
public interface EssService {

    /** GET /ess */
    EssResponse getEss(EmployeeActorContext ctx);
}
