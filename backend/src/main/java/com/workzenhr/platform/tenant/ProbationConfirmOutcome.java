package com.workzenhr.platform.tenant;

/** Result of the status-guarded probation confirmation claim. */
public enum ProbationConfirmOutcome {

    /** No live employee with that id in the tenant. */
    NOT_FOUND,

    /** The employee exists but is not currently on probation (already confirmed, exited, …). */
    NOT_ON_PROBATION,

    /** This call performed the PROBATION → ACTIVE transition. */
    CONFIRMED
}
