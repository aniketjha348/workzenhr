package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Toggle one emoji reaction on an announcement (max 16 chars, e.g. one emoji). */
public record ToggleReactionRequest(
        @NotBlank @Size(max = 16) String emoji) {
}
