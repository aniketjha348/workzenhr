package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure level-satisfaction arithmetic for approval chains, extracted verbatim
 * from {@code ApprovalChainServiceImpl}. Persistence (saving skipped
 * siblings, recording decisions) stays in the facade; this helper only reads
 * step statuses.
 */
final class ApprovalLevelEvaluator {

    private ApprovalLevelEvaluator() {
    }

    /** Steps that share a level number. */
    static List<ApprovalStep> stepsAtLevel(List<ApprovalStep> chain, Integer level) {
        List<ApprovalStep> result = new ArrayList<>();
        for (ApprovalStep candidate : chain) {
            if (candidate != null && candidate.getLevel() != null && candidate.getLevel().equals(level)) {
                result.add(candidate);
            }
        }
        return result;
    }

    /**
     * True when no earlier level still has a pending approver. An earlier
     * level with at least one approval and no rejection is settled.
     */
    static boolean earlierLevelsSettled(List<ApprovalStep> chain, Integer level) {
        if (chain == null || level == null) {
            return true;
        }
        for (ApprovalStep candidate : chain) {
            if (candidate == null || candidate.getLevel() == null) {
                continue;
            }
            if (candidate.getLevel() < level && candidate.getStatus() == ApprovalStepStatus.PENDING) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a level's approvers have collectively satisfied it:
     * <ul>
     *   <li>{@code ANY_ONE}: any approval satisfies the level.</li>
     *   <li>{@code ALL}: every non-skipped approver must approve.</li>
     *   <li>{@code SINGLE} (or a legacy row): the single pending step decides it.</li>
     * </ul>
     * A level whose only steps were SKIPPED (no resolvable approver) is
     * considered satisfied so the chain can move on.
     */
    static boolean levelSatisfied(List<ApprovalStep> levelSteps) {
        if (levelSteps.isEmpty()) {
            return true;
        }
        ApprovalMode mode = modeOf(levelSteps.get(0));
        long required = levelSteps.stream()
                .filter(s -> s.getStatus() != ApprovalStepStatus.SKIPPED)
                .count();
        long approved = levelSteps.stream()
                .filter(s -> s.getStatus() == ApprovalStepStatus.APPROVED)
                .count();
        if (required == 0) {
            return true;
        }
        return switch (mode) {
            case ANY_ONE -> approved >= 1;
            case ALL -> approved == required;
            case SINGLE -> approved >= 1;
        };
    }

    static ApprovalMode modeOf(ApprovalStep step) {
        if (step == null || step.getMode() == null || step.getMode().isBlank()) {
            return ApprovalMode.SINGLE;
        }
        try {
            return ApprovalMode.valueOf(step.getMode());
        } catch (IllegalArgumentException e) {
            return ApprovalMode.SINGLE;
        }
    }
}
