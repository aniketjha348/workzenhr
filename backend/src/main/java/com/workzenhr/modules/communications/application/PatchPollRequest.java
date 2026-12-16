package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Mirrors {@code PollPatchSchema}: action close|reopen. */
public record PatchPollRequest(
        @NotBlank @Pattern(regexp = "close|reopen") String action) {
}
