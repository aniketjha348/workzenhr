package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tenant-wide access trail (issue #116). The permission gate is the same as
 * the per-document trail ({@code documents:write} or
 * {@code documents:read_all}); document names are resolved for display and
 * rows whose document was hard-deleted keep a null name.
 */
@Service
public class DocumentAccessTrailServiceImpl implements DocumentAccessTrailService {

    private final DocumentAccessLogRepository accessLogRepository;
    private final DocumentRepository documentRepository;

    public DocumentAccessTrailServiceImpl(DocumentAccessLogRepository accessLogRepository,
                                          DocumentRepository documentRepository) {
        this.accessLogRepository = accessLogRepository;
        this.documentRepository = documentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentAccessTrailPageResponse search(DocumentActorContext ctx, DocumentAccessTrailQuery query) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        if (!DocumentServiceImpl.hasPermission(ctx, "documents:write")
                && !DocumentServiceImpl.hasPermission(ctx, "documents:read_all")) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You need document management permission to view the access trail.");
        }
        int page = query == null || query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query == null || query.pageSize() == null || query.pageSize() < 1
                ? 25 : Math.min(query.pageSize(), 100);
        String documentId = trimToNull(query == null ? null : query.documentId());
        String action = trimToNull(query == null ? null : query.action());
        String actor = trimToNull(query == null ? null : query.actor());
        String actorLower = actor == null ? null : actor.toLowerCase(java.util.Locale.ROOT);

        Page<DocumentAccessLog> result = accessLogRepository.searchTenantLogs(
                tenantId, documentId, action, actorLower, PageRequest.of(page - 1, pageSize));

        Map<String, String> names = new HashMap<>();
        if (result != null && result.getContent() != null) {
            List<String> ids = result.getContent().stream()
                    .map(DocumentAccessLog::getDocumentId)
                    .filter(id -> id != null)
                    .distinct()
                    .toList();
            if (!ids.isEmpty()) {
                for (Document document : documentRepository.findAllById(ids)) {
                    if (document != null && document.getTenantId() != null
                            && document.getTenantId().equals(tenantId)) {
                        names.put(document.getId(), document.getName());
                    }
                }
            }
        }

        List<DocumentAccessTrailRowDTO> rows = new ArrayList<>();
        if (result != null && result.getContent() != null) {
            for (DocumentAccessLog log : result.getContent()) {
                rows.add(new DocumentAccessTrailRowDTO(
                        log.getId(),
                        log.getDocumentId(),
                        names.get(log.getDocumentId()),
                        log.getDocumentVersionId(),
                        log.getUserId(),
                        log.getActorEmail(),
                        log.getAction(),
                        log.getIp(),
                        log.getCreatedAt() == null ? null : log.getCreatedAt().toString()));
            }
        }
        return new DocumentAccessTrailPageResponse(
                rows, result == null ? 0 : result.getTotalElements(), page, pageSize);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
