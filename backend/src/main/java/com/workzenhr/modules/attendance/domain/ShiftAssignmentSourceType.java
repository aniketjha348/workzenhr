package com.workzenhr.modules.attendance.domain;

/**
 * Who a {@code ShiftAssignment} applies to. Resolution precedence (strongest
 * first) is EMPLOYEE &gt; DEPARTMENT &gt; TEAM &gt; LOCATION &gt; DESIGNATION in
 * {@code ShiftAssignmentResolver}; the legacy single {@code Employee.shiftId}
 * and the tenant default sit below all of these tiers.
 */
public enum ShiftAssignmentSourceType {
    EMPLOYEE,
    DEPARTMENT,
    TEAM,
    LOCATION,
    DESIGNATION
}
