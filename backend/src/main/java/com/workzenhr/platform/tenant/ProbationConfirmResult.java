package com.workzenhr.platform.tenant;

/**
 * Outcome plus the identity facts the caller needs for its audit summary.
 *
 * @param outcome      what happened
 * @param employeeName first + last name (null when the employee was not found)
 * @param employeeCode tenant employee code (null when the employee was not found)
 */
public record ProbationConfirmResult(
        ProbationConfirmOutcome outcome,
        String employeeName,
        String employeeCode) {

    public static ProbationConfirmResult notFound() {
        return new ProbationConfirmResult(ProbationConfirmOutcome.NOT_FOUND, null, null);
    }

    public static ProbationConfirmResult notOnProbation(String name, String code) {
        return new ProbationConfirmResult(ProbationConfirmOutcome.NOT_ON_PROBATION, name, code);
    }

    public static ProbationConfirmResult confirmed(String name, String code) {
        return new ProbationConfirmResult(ProbationConfirmOutcome.CONFIRMED, name, code);
    }
}
