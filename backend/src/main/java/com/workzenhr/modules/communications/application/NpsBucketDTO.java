package com.workzenhr.modules.communications.application;

/** Count of answers at one NPS score (0-10). */
public record NpsBucketDTO(int score, long count) {
}
