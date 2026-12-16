package com.workzenhr.modules.documents.application;

import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.platform.tenant.EmployeeDocumentHistoryPort;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Documents-module implementation of the employees-detail document-history
 * port. Reuses the documents repository and the same {@code canSeeDocument}
 * visibility tiers as the documents list endpoint, newest 50 rows first, and
 * enriches {@code employeeName} through the optional {@code EmployeeProfilePort}
 * (null when unavailable — never fabricated).
 */
@Component
@Transactional(readOnly = true)
public class EmployeeDocumentHistoryAdapter implements EmployeeDocumentHistoryPort {

    private static final int MAX_ROWS = 50;

    private final DocumentRepository documentRepository;
    private EmployeeProfilePort employeeProfilePort;

    public EmployeeDocumentHistoryAdapter(DocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    @Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    @Override
    public List<DocumentFact> documentsForEmployee(String tenantId, String employeeId,
                                                   String viewerEmployeeId, List<String> viewerPermissions) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return List.of();
        }
        Page<Document> page = documentRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                        tenantId, employeeId, PageRequest.of(0, MAX_ROWS));
        List<Document> rows = page == null || page.getContent() == null ? List.of() : page.getContent();
        if (rows.isEmpty()) {
            return List.of();
        }
        DocumentActorContext viewer = new DocumentActorContext(
                tenantId, "", "", "", viewerPermissions, viewerEmployeeId);
        String employeeName = employeeProfilePort == null
                ? null
                : employeeProfilePort.profileById(tenantId, employeeId)
                        .map(EmployeeProfilePort.EmployeeProfile::displayName)
                        .orElse(null);
        List<DocumentFact> facts = new ArrayList<>(rows.size());
        for (Document row : rows) {
            if (row == null || !DocumentServiceImpl.canAccessDocument(viewer, row.getEmployeeId(), row.getVisibility())) {
                continue;
            }
            facts.add(new DocumentFact(
                    row.getId(),
                    row.getName(),
                    row.getCategory(),
                    row.getEmployeeId(),
                    employeeName,
                    row.getSizeBytes() == null ? null : row.getSizeBytes().longValue(),
                    row.getMimeType(),
                    row.getVisibility(),
                    row.getExpiresAt(),
                    row.getUploadedBy(),
                    row.getCreatedAt() == null ? null : row.getCreatedAt().toString()));
        }
        return facts;
    }
}
