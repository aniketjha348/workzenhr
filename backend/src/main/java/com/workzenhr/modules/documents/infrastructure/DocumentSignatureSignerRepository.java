package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.DocumentSignatureSigner;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Signer rows for a signature envelope, ordered by the requested signing order. */
public interface DocumentSignatureSignerRepository extends JpaRepository<DocumentSignatureSigner, String> {

    List<DocumentSignatureSigner> findByTenantIdAndRequestIdOrderBySignerOrderAsc(
            String tenantId, String requestId);

    List<DocumentSignatureSigner> findByTenantIdAndRequestIdInOrderBySignerOrderAsc(
            String tenantId, Collection<String> requestIds);
}
