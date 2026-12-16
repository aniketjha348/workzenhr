package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Foundation read contract for the documents-owned employee document list
 * embedded by the employees-module detail response (ArchUnit forbids the
 * employees module from importing documents).
 *
 * <p>The documents module's adapter applies the same {@code canSeeDocument}
 * visibility tiers the documents list endpoint uses (own documents, ALL, HR,
 * PAYROLL, MANAGERS permissions) and returns the newest rows first. Absent
 * adapters or failures yield an empty list — never fabricated rows.
 */
public interface EmployeeDocumentHistoryPort {

    /** One document row after visibility filtering, with employee name when known. */
    record DocumentFact(
            String id,
            String name,
            String category,
            String employeeId,
            String employeeName,
            Long sizeBytes,
            String mimeType,
            String visibility,
            String expiresAt,
            String uploadedBy,
            String createdAt) {
    }

    /**
     * Documents visible to the viewer for the target employee, newest first.
     * Never {@code null}; empty when no visible documents exist.
     *
     * @param viewerEmployeeId  the signed-in user's own employee id (nullable)
     * @param viewerPermissions the signed-in user's resolved permissions (nullable)
     */
    List<DocumentFact> documentsForEmployee(String tenantId, String employeeId,
                                            String viewerEmployeeId, List<String> viewerPermissions);
}
