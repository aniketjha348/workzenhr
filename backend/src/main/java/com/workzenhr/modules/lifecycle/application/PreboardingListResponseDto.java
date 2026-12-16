package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** Preboarding register page (newest first, cap 100). */
public record PreboardingListResponseDto(List<PreboardingDto> rows) {
}
