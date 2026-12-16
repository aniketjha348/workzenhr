package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** Preboarding record + its field reviews (oldest first). */
public record PreboardingDetailResponseDto(PreboardingDto record, List<FieldReviewDto> reviews) {
}
