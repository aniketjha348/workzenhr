package com.workzenhr.modules.recruitment.application;

/**
 * TS patch payload {@code { candidate, employeeId? }}. {@code employeeId} is {@code null} when no
 * employee record was created (TS omits the key; the UI only checks truthiness — see docs Risks).
 */
public record CandidatePatchResponseDTO(CandidateDTO candidate, String employeeId) {}
