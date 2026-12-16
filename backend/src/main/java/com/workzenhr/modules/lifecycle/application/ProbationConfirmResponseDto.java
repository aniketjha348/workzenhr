package com.workzenhr.modules.lifecycle.application;

/** {@code { employee: { id } }} returned by POST /lifecycle/probation. */
public record ProbationConfirmResponseDto(ProbationConfirmedEmployeeDto employee) {
}
