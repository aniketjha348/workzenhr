package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.DocumentVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Version-chain persistence (issue #116). Rows are append-only by convention:
 * the service never updates or deletes an existing version, it only appends
 * the next number and moves the parent document's pointer.
 */
public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, String> {

    List<DocumentVersion> findByTenantIdAndDocumentIdOrderByVersionNumberDesc(String tenantId, String documentId);

    Optional<DocumentVersion> findByIdAndTenantIdAndDocumentId(String id, String tenantId, String documentId);
}
