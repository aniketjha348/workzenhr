package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterTemplateDTO} (types.ts). {@code kind}: EXPERIENCE |
 * RELIEVING | EMPLOYMENT_PROOF | ADDRESS_PROOF | SALARY_PROOF | CUSTOM.
 */
public record LetterTemplateDTO(
        String id, String name, String kind, String body, Boolean requiresApproval, Boolean active) {
}
