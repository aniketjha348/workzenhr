package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.Document;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Port of {@code repositories/document.repository.server.ts}. The TS list
 * query pushes visibility/search/expiring predicates into SQL dynamically;
 * the implementation will combine these derived queries (or a Criteria
 * specification) — pagination stays in the database over visible rows only.
 */
public interface DocumentRepository extends JpaRepository<Document, String> {

    Optional<Document> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    Page<Document> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<Document> findByTenantIdAndCategoryAndDeletedAtIsNullOrderByCreatedAtDesc(
            String tenantId, String category, Pageable pageable);

    Page<Document> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String tenantId, String employeeId, Pageable pageable);
}
