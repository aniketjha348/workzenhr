package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Read-only contract feeding attendance loss-of-pay (LOP) days into payroll
 * computation (Wave AC; fractional since Wave AD). Lives in the tenant
 * foundation so the payroll business module never imports the attendance
 * module (ArchUnit: business-to-business module imports are forbidden; the
 * adapter lives in the owning module's infrastructure).
 *
 * <p>Semantics (documented policy): {@code ABSENT} counts 1.0 day and
 * {@code HALF_DAY} counts 0.5 day. {@code ON_LEAVE} is treated as paid leave
 * (no LOP) - an approved-leave row is therefore never double-deducted here;
 * a day on unpaid leave, if the leave module records it as {@code ABSENT},
 * counts once through this feed and is not also subtracted elsewhere (the
 * payroll manual input, when present for an employee, replaces rather than
 * adds to this feed). All other statuses count 0.</p>
 *
 * <p>Callers must pass the server-resolved tenant id. Employees with no
 * LOP rows in the window are simply absent from the returned map.</p>
 */
public interface AttendanceLopPort {

    /**
     * LOP days per employee (ABSENT = 1, HALF_DAY = 0.5) for {@code tenantId}
     * between {@code from} and {@code to} (inclusive). Never null; empty when
     * no attendance rows exist in the window.
     */
    Map<String, BigDecimal> lopDaysByEmployee(String tenantId, LocalDate from, LocalDate to);
}
