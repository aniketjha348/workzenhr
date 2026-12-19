package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /feed/posts body. */
public record CreateFeedPostRequest(
        @NotBlank @Size(max = 2000) String body) {
}
