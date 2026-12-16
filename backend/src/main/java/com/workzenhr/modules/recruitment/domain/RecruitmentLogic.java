package com.workzenhr.modules.recruitment.domain;

import java.util.List;
import java.util.Objects;

/**
 * Pure recruitment pipeline rules — port of {@code services/recruitment-logic.ts} (no Spring,
 * no I/O; unit-testable exactly like the TS original in {@code tests/unit/recruitment-logic.test.ts}).
 *
 * <p>Kept in {@code domain/} because it is pure logic, not a service implementation: the future
 * {@code CandidateService} implementation must enforce {@link #isLegalCandidateTransition} and the
 * future {@code JobService} implementation must enforce {@link #isValidSalaryRange} on the merged
 * patch band, exactly as the TS services do.</p>
 */
public final class RecruitmentLogic {

    public static final List<String> CANDIDATE_STAGES =
            List.of("APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED");

    private RecruitmentLogic() {}

    /**
     * Legal next stages from a candidate's current stage: the funnel advances one step at a
     * time (APPLIED -&gt; SCREENING -&gt; INTERVIEW -&gt; OFFER -&gt; HIRED), any active stage can
     * be REJECTED, and HIRED / REJECTED are terminal. Unknown stages fail closed (no legal moves).
     */
    public static List<String> nextCandidateStages(String from) {
        if (from == null) {
            return List.of();
        }
        return switch (from) {
            case "APPLIED" -> List.of("SCREENING", "REJECTED");
            case "SCREENING" -> List.of("INTERVIEW", "REJECTED");
            case "INTERVIEW" -> List.of("OFFER", "REJECTED");
            case "OFFER" -> List.of("HIRED", "REJECTED");
            default -> List.of();
        };
    }

    /** Same-stage "moves" are no-ops (e.g. a rating patch that echoes the stage). */
    public static boolean isLegalCandidateTransition(String from, String to) {
        return Objects.equals(from, to) || (to != null && nextCandidateStages(from).contains(to));
    }

    /** A salary band is valid when both bounds (when set) are ordered. */
    public static boolean isValidSalaryRange(Integer min, Integer max) {
        return min == null || max == null || max >= min;
    }
}
