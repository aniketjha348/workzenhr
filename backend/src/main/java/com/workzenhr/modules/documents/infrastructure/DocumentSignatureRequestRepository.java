package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tenant-scoped signature-envelope persistence (issue #116). */
public interface DocumentSignatureRequestRepository extends JpaRepository<DocumentSignatureRequest, String> {

    Optional<DocumentSignatureRequest> findByIdAndTenantId(String id, String tenantId);

    List<DocumentSignatureRequest> findByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(
            String tenantId, String subjectType, String subjectId);

    Optional<DocumentSignatureRequest> findFirstByTenantIdAndSubjectTypeAndSubjectIdOrderByCreatedAtDesc(
            String tenantId, String subjectType, String subjectId);

    Optional<DocumentSignatureRequest> findFirstByTenantIdAndLetterRequestIdOrderByCreatedAtDesc(
            String tenantId, String letterRequestId);

    List<DocumentSignatureRequest> findByTenantIdAndLetterRequestIdInOrderByCreatedAtDesc(
            String tenantId, Collection<String> letterRequestIds);

    List<DocumentSignatureRequest> findByTenantIdAndDocumentIdInOrderByCreatedAtDesc(
            String tenantId, Collection<String> documentIds);
}
