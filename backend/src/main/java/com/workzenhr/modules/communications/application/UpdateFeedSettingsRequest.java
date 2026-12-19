package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotNull;

/** PATCH /feed/settings body. */
public record UpdateFeedSettingsRequest(
        @NotNull Boolean greetingsEnabled) {
}
