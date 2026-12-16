// WorkZen HR — pure recruitment pipeline rules shared by the tenant API
// routes and the tenant UI (keep the two in sync through this module).
// Unit-tested in tests/unit/recruitment-logic.test.ts.
// Moved verbatim from `src/lib/recruitment-logic.ts` (Wave 9); a re-export
// stub remains at the old path. No `.server.` suffix: this file is pure and
// is imported by the client page.

export const CANDIDATE_STAGES = ["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"] as const;
export type CandidateStage = (typeof CANDIDATE_STAGES)[number];

/**
 * Legal next stages from a candidate's current stage: the funnel advances one
 * step at a time (APPLIED → SCREENING → INTERVIEW → OFFER → HIRED), any active
 * stage can be REJECTED, and HIRED / REJECTED are terminal. Unknown stages
 * fail closed (no legal moves).
 */
export function nextCandidateStages(from: string): CandidateStage[] {
  switch (from) {
    case "APPLIED":
      return ["SCREENING", "REJECTED"];
    case "SCREENING":
      return ["INTERVIEW", "REJECTED"];
    case "INTERVIEW":
      return ["OFFER", "REJECTED"];
    case "OFFER":
      return ["HIRED", "REJECTED"];
    default:
      return [];
  }
}

/** Same-stage "moves" are no-ops (e.g. a rating patch that echoes the stage). */
export function isLegalCandidateTransition(from: string, to: string): boolean {
  return from === to || nextCandidateStages(from).includes(to as CandidateStage);
}

/** A salary band is valid when both bounds (when set) are ordered. */
export function isValidSalaryRange(min: number | null | undefined, max: number | null | undefined): boolean {
  return min == null || max == null || max >= min;
}
