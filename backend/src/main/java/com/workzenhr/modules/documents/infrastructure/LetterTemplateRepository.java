package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.LetterTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Port of the template queries in {@code repositories/letter.repository.server.ts}.
 * Managers see inactive templates too; other members only active ones.
 */
public interface LetterTemplateRepository extends JpaRepository<LetterTemplate, String> {

    List<LetterTemplate> findByTenantIdAndDeletedAtIsNullOrderByActiveDescNameAsc(String tenantId);

    List<LetterTemplate> findByTenantIdAndDeletedAtIsNullAndActiveTrueOrderByActiveDescNameAsc(String tenantId);

    Optional<LetterTemplate> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * Name lookup backing the TS partial unique index
     * {@code (tenantId, name) WHERE deletedAt IS NULL} duplicate-name guard
     * (service layer; the index itself is migration-level, see entity docs).
     */
    Optional<LetterTemplate> findByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);

    /** Existence counterpart of {@link #findByTenantIdAndNameAndDeletedAtIsNull} for the duplicate guard. */
    boolean existsByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);
}
