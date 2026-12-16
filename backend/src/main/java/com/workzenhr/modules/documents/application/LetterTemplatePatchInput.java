package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterTemplatePatchSchema}: every field optional, but at
 * least one must be provided; null means "leave unchanged" (TS drops
 * undefined fields before the update).
 */
public record LetterTemplatePatchInput(
        String name, String kind, String body, Boolean requiresApproval, Boolean active) {
}
