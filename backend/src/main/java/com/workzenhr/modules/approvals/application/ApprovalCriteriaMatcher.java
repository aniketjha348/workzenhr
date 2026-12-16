package com.workzenhr.modules.approvals.application;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure criteria matching for approval levels, extracted verbatim from
 * {@code ApprovalChainServiceImpl} (module context is not consulted here:
 * the caller already selected workflows by module). No state, no I/O.
 */
final class ApprovalCriteriaMatcher {

    private ApprovalCriteriaMatcher() {
    }

    /** True when a level's optional criteria match this request. */
    static boolean matches(ApprovalWorkflowLevel level, ApprovalContext context) {
        if (level == null) {
            return false;
        }
        ApprovalWorkflowLevelCriteria criteria = level.criteria();
        if (criteria == null || context == null) {
            return true;
        }
        if (criteria.leaveTypeIds() != null && !criteria.leaveTypeIds().isEmpty()
                && (context.leaveTypeId() == null || !criteria.leaveTypeIds().contains(context.leaveTypeId()))) {
            return false;
        }
        if (criteria.departmentIds() != null && !criteria.departmentIds().isEmpty()
                && (context.departmentId() == null
                || !criteria.departmentIds().contains(context.departmentId()))) {
            return false;
        }
        if (!within(criteria.minDays(), criteria.maxDays(), context.days())) {
            return false;
        }
        return within(criteria.minAmount(), criteria.maxAmount(), context.amount());
    }

    /** Criteria leave-type/department ids not in the known set (first-seen order). */
    static UnknownCriteriaIds unknownCriteriaIds(List<ApprovalWorkflowLevel> levels,
                                                 Set<String> knownLeaveTypeIds,
                                                 Set<String> knownDepartmentIds) {
        Set<String> leaveTypes = new LinkedHashSet<>();
        Set<String> departments = new LinkedHashSet<>();
        if (levels != null) {
            for (ApprovalWorkflowLevel level : levels) {
                if (level == null || level.criteria() == null) {
                    continue;
                }
                if (level.criteria().leaveTypeIds() != null) {
                    for (String id : level.criteria().leaveTypeIds()) {
                        if (knownLeaveTypeIds == null || !knownLeaveTypeIds.contains(id)) {
                            leaveTypes.add(id);
                        }
                    }
                }
                if (level.criteria().departmentIds() != null) {
                    for (String id : level.criteria().departmentIds()) {
                        if (knownDepartmentIds == null || !knownDepartmentIds.contains(id)) {
                            departments.add(id);
                        }
                    }
                }
            }
        }
        return new UnknownCriteriaIds(List.copyOf(leaveTypes), List.copyOf(departments));
    }

    private static boolean within(BigDecimal min, BigDecimal max, BigDecimal value) {
        if (min == null && max == null) {
            return true;
        }
        if (value == null) {
            return false;
        }
        if (min != null && value.compareTo(min) < 0) {
            return false;
        }
        return max == null || value.compareTo(max) <= 0;
    }
}
