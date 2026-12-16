package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mirrors {@code PollVoteSchema}: optionId of an option belonging to the poll. */
public record VotePollRequest(
        @NotBlank @Size(max = 64) String optionId) {
}
