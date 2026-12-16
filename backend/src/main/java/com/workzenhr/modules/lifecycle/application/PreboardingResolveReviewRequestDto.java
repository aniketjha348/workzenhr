package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Size;

/** HR resolves a field review (optionally with a resolution note). */
public record PreboardingResolveReviewRequestDto(@Size(max = 1000) String comment) {
}
