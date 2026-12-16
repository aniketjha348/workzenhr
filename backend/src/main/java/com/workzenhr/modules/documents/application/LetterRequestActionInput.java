package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterRequestActionSchema} for PATCH /letters/requests/{id}:
 * action approve | reject | issue; reviewNote max 300 (optional).
 */
public record LetterRequestActionInput(String action, String reviewNote) {
}
