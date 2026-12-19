package com.workzenhr.modules.employees.application;

/**
 * One missing item on a profile-completeness check (issue #108). {@code
 * section} tells the UI where to send the user: {@code personal} or {@code
 * employment} open the employee edit dialog, the others anchor to the
 * matching profile section below the cards.
 */
public record ProfileCompletenessItemDTO(
        String key,
        String label,
        String section) {
}
