package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Foundation read hook: a frozen snapshot of a documents-owned letter
 * template for the lifecycle offer flow. The lifecycle module may not import
 * the documents module (ArchUnit), and must not fake letter generation, so
 * the offer service copies {@code templateId} plus this snapshot (name /
 * kind / body at create time) and records the documents-issued
 * {@code LetterRequest} id on the offer once that flow runs (integration
 * point: documents-owned adapter over {@code LetterTemplateRepository}).
 *
 * <p>Optional collaborator: deployments without an adapter fall back to a
 * caller-supplied snapshot on the offer create request, never to invented
 * body text.</p>
 */
public interface LetterTemplateSnapshotPort {

    /**
     * Snapshot of the template for the tenant, or empty when the template
     * does not exist in the tenant (never {@code null}).
     */
    Optional<LetterTemplateSnapshot> findSnapshot(String tenantId, String templateId);

    /** Primitive template snapshot (documents-owned fields, copied verbatim). */
    record LetterTemplateSnapshot(String templateId, String name, String kind, String body) {
    }
}
