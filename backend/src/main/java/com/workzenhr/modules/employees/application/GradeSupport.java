package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;

/**
 * Grade (V15) decision logic for {@link OrganizationServiceImpl}: availability
 * in this deployment, duplicate-name, level-range and delete-in-use rules.
 * Repo-free by design — the facade/kind support performs the reads (exists /
 * count) and writes (save) and passes the fetched values here; when each rule
 * fires and its message are unchanged from the pre-split facade.
 */
final class GradeSupport {

    private final boolean available;

    GradeSupport(boolean available) {
        this.available = available;
    }

    void requireAvailable() {
        if (!available) {
            throw new BusinessException("Grades are not available in this deployment.");
        }
    }

    void assertNoDuplicate(boolean duplicateExists) {
        if (duplicateExists) {
            throw new BusinessException("A grade with this name already exists.");
        }
    }

    void assertLevelInRange(Integer level) {
        if (level != null && level < 0) {
            throw new BusinessException("Grade level must not be negative.");
        }
    }

    void assertNotLinkedToDesignations(long linkedDesignations) {
        if (linkedDesignations > 0) {
            throw new BusinessException("This grade is still assigned to designations.");
        }
    }
}
