package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterTemplateCreateSchema} (validators/letter.schema.ts):
 * name trimmed 2..80; kind one of the LETTER_KINDS; body trimmed 10..8000
 * containing at least one {@code {{placeholder}}}; requiresApproval/active
 * optional (service defaults true/true).
 */
public record LetterTemplateCreateInput(
        String name, String kind, String body, Boolean requiresApproval, Boolean active) {
}
