package com.workzenhr.modules.performance.application;

import java.util.List;

/** Template row returned by the template builder (issue #113). */
public record AppraisalTemplateDTO(
        String id,
        String name,
        String description,
        List<TemplateQuestionDTO> questions,
        Integer ratingScaleMax,
        String status,
        String createdAt,
        String updatedAt
) {
}
