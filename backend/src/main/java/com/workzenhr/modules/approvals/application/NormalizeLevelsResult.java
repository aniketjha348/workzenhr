package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Result of {@code normalizeLevels}: the normalised levels plus validation errors (empty when valid). */
public record NormalizeLevelsResult(List<ApprovalWorkflowLevel> levels, List<String> errors) {
}
