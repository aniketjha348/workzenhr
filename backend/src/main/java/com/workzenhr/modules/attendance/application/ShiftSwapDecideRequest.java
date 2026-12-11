package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Decide a pending swap: {@code action} is "approve" or "reject" (correction-review convention). */
public record ShiftSwapDecideRequest(
        @NotBlank String action,
        @Size(max = 512) String note) {
}
