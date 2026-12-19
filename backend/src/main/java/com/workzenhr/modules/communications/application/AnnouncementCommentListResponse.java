package com.workzenhr.modules.communications.application;

import java.util.List;

/** Comments of one announcement, newest last. */
public record AnnouncementCommentListResponse(List<AnnouncementCommentDTO> comments) {

    public AnnouncementCommentListResponse {
        comments = comments == null ? List.of() : List.copyOf(comments);
    }
}
