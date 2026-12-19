package com.workzenhr.modules.recruitment.application;

/**
 * Requisition row (issue #112). {@code departmentId} stays an id: department
 * names are employees-owned and are not resolved here (module boundary).
 * {@code jobOpeningTitle} is this module's linked opening title.
 */
public record RequisitionDTO(
        String id,
        String title,
        String departmentId,
        int headcount,
        Integer budgetMax,
        String status,
        String jobOpeningId,
        String jobOpeningTitle,
        String requestedBy,
        String decidedBy,
        String decidedAt,
        String decisionNote,
        String notes,
        String createdAt,
        String updatedAt) {
}
