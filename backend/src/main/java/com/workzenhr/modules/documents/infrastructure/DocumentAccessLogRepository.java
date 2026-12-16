package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Port of the access-log queries in {@code document.repository.server.ts} (latest rows first; TS caps at 50 via Pageable). */
public interface DocumentAccessLogRepository extends JpaRepository<DocumentAccessLog, String> {

    List<DocumentAccessLog> findByTenantIdAndDocumentIdOrderByCreatedAtDesc(
            String tenantId, String documentId, Pageable pageable);
}
