package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Criteria ids not present in the known tenant set. Mirrors the {@code unknownCriteriaIds} result. */
public record UnknownCriteriaIds(List<String> leaveTypeIds, List<String> departmentIds) {
}
