package com.workzenhr.modules.approvals.application;

/** Outcome of recording a step decision. Mirrors {@code ChainOutcome} in the TS decision service. */
public enum ChainOutcome {
    CONTINUE,
    APPROVED,
    REJECTED
}
