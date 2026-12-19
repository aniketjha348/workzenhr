package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for adding a comment to an announcement (1-2000 chars). */
public record CreateAnnouncementCommentRequest(
        @NotBlank @Size(max = 2000) String body) {
}
