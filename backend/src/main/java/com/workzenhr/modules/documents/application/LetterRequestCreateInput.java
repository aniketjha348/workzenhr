package com.workzenhr.modules.documents.application;

/** Port of {@code LetterRequestCreateSchema}: templateId (required), note trimmed max 300 (optional). */
public record LetterRequestCreateInput(String templateId, String note) {
}
