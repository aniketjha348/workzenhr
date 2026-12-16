package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApproverType;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure level normalisation, extracted verbatim from
 * {@code ApprovalChainServiceImpl.normalizeLevels}: at most {@value #MAX_LEVELS}
 * levels (error only — every level is still normalised), ROLE needs a role,
 * USER needs a user, MANAGER depth defaults to 1 and clamps to 1..5, and
 * inverted day/amount ranges are flagged. Normalised levels are rebuilt with
 * the seven-field constructor exactly as before.
 */
final class ApprovalLevelNormalizer {

    static final int MAX_LEVELS = 5;

    private ApprovalLevelNormalizer() {
    }

    static NormalizeLevelsResult normalize(List<ApprovalWorkflowLevel> levels) {
        List<ApprovalWorkflowLevel> normalized = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        if (levels == null || levels.isEmpty()) {
            errors.add("At least one approval level is required.");
            return new NormalizeLevelsResult(List.of(), errors);
        }
        if (levels.size() > MAX_LEVELS) {
            errors.add("A workflow can have at most " + MAX_LEVELS + " levels.");
        }
        int order = 0;
        for (ApprovalWorkflowLevel level : levels) {
            order++;
            if (level == null || level.approverType() == null) {
                errors.add("Level " + order + " needs an approver type.");
                continue;
            }
            if (level.approverType() == ApproverType.ROLE
                    && (level.approverRole() == null || level.approverRole().isBlank())) {
                errors.add("Level " + order + " needs a role.");
            }
            if (level.approverType() == ApproverType.USER
                    && (level.approverUserId() == null || level.approverUserId().isBlank())) {
                errors.add("Level " + order + " needs a user.");
            }
            Integer depth = level.managerDepth();
            if (level.approverType() == ApproverType.MANAGER) {
                depth = depth == null ? 1 : Math.max(1, Math.min(5, depth));
            }
            ApprovalWorkflowLevelCriteria criteria = level.criteria();
            if (criteria != null) {
                if (criteria.minDays() != null && criteria.maxDays() != null
                        && criteria.minDays().compareTo(criteria.maxDays()) > 0) {
                    errors.add("Level " + order + " days range is inverted.");
                }
                if (criteria.minAmount() != null && criteria.maxAmount() != null
                        && criteria.minAmount().compareTo(criteria.maxAmount()) > 0) {
                    errors.add("Level " + order + " amount range is inverted.");
                }
            }
            normalized.add(new ApprovalWorkflowLevel(order, level.approverType(), level.approverRole(),
                    level.approverUserId(), depth, level.label(), criteria));
        }
        return new NormalizeLevelsResult(List.copyOf(normalized), List.copyOf(errors));
    }
}
