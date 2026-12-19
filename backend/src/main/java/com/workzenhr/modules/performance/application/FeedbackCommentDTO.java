package com.workzenhr.modules.performance.application;

/**
 * One 360 comment in the aggregate. Anonymous comments carry no author;
 * attributed ones name the rater.
 */
public record FeedbackCommentDTO(
        String authorName,
        String comment,
        boolean anonymous
) {
}
