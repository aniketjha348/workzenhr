package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Profile completeness for one employee (issue #108): percent of the
 * required profile items that are filled, plus the missing ones so the
 * detail page can render actionable links. Required items are the
 * non-sensitive identity/contact fields, the employment placement fields and
 * at least one education/experience/skill row; dependants and certifications
 * are optional (not every employee has them) and are never counted.
 */
public record ProfileCompletenessDTO(
        int percent,
        int completed,
        int total,
        List<ProfileCompletenessItemDTO> missing) {

    public ProfileCompletenessDTO {
        missing = missing == null ? List.of() : List.copyOf(missing);
    }
}
