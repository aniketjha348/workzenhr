package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.platform.tenant.LetterTemplateSnapshotPort;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Documents-owned adapter for {@link LetterTemplateSnapshotPort}: a frozen
 * snapshot of a tenant letter template for the lifecycle offer flow, loaded
 * through {@link LetterTemplateRepository} so the lifecycle module never
 * imports this module (ArchUnit) and never invents template text.
 *
 * <p>Contract mirrors the other employees/documents port adapters: blank ids
 * and templates that do not exist in the tenant (including another tenant's
 * template and soft-deleted rows, both excluded by the repository's
 * tenant-scoped {@code deletedAtIsNull} finder) yield
 * {@link Optional#empty()}, never {@code null}; the lifecycle caller then
 * falls back to its caller-supplied snapshot. The snapshot fields are copied
 * verbatim from the stored template, exactly as
 * {@code LetterTemplateServiceImpl#toDTO} exposes them.</p>
 */
@Component
public class LetterTemplateSnapshotAdapter implements LetterTemplateSnapshotPort {

    private final LetterTemplateRepository letterTemplateRepository;

    public LetterTemplateSnapshotAdapter(LetterTemplateRepository letterTemplateRepository) {
        this.letterTemplateRepository = letterTemplateRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LetterTemplateSnapshot> findSnapshot(String tenantId, String templateId) {
        if (isBlank(tenantId) || isBlank(templateId)) {
            return Optional.empty();
        }
        // Repository finder is (id, tenantId); the port is (tenantId, templateId).
        Optional<LetterTemplate> found = letterTemplateRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(templateId.trim(), tenantId.trim());
        if (found == null) {
            return Optional.empty();
        }
        return found.map(this::toSnapshot);
    }

    private LetterTemplateSnapshot toSnapshot(LetterTemplate template) {
        return new LetterTemplateSnapshot(
                template.getId(),
                template.getName(),
                template.getKind(),
                template.getBody());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
