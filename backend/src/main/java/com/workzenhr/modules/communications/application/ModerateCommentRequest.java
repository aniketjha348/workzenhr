package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotNull;

/** Moderation action on a comment: hide or restore it. */
public record ModerateCommentRequest(
        @NotNull Boolean hidden) {
}
