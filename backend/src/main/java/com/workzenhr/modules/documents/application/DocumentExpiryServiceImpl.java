package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import com.workzenhr.platform.tenant.TenantDates;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expiry implementation (issue #116) on top of the existing register query:
 * the same visibility predicate as the list endpoint decides which expiring
 * rows an actor may see, so the summary never leaks a document the caller
 * could not open.
 *
 * <p>Limitation (documented, not hidden): the summary scans at most 500
 * visible rows per call; a tenant with more expiring documents sees the
 * newest 500 and the counts describe that window. Reminders are sent only to
 * the document's linked employee login; documents without a linked employee
 * are reported as skipped for manual follow-up.
 */
@Service
public class DocumentExpiryServiceImpl implements DocumentExpiryService {

    private static final int MAX_SCAN = 500;

    private final DocumentRepository documentRepository;
    private final ObjectProvider<EmployeeNotificationPort> notificationPortProvider;
    private final ObjectProvider<EmployeeProfilePort> profilePortProvider;

    public DocumentExpiryServiceImpl(DocumentRepository documentRepository,
                                     ObjectProvider<EmployeeNotificationPort> notificationPortProvider,
                                     ObjectProvider<EmployeeProfilePort> profilePortProvider) {
        this.documentRepository = documentRepository;
        this.notificationPortProvider = notificationPortProvider;
        this.profilePortProvider = profilePortProvider;
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentExpirySummaryDTO summary(DocumentActorContext ctx, Integer days) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        int window = days == null || days < 1 ? 60 : Math.min(days, 365);
        List<Document> documents = scanExpiring(ctx, tenantId, window);
        Map<String, EmployeeProfilePort.EmployeeProfile> profiles = profiles(tenantId, documents);
        LocalDate today = TenantDates.today(tenantId);

        int expired = 0;
        int due7 = 0;
        int due30 = 0;
        int due60 = 0;
        List<DocumentExpiryRowDTO> rows = new ArrayList<>();
        for (Document document : documents) {
            LocalDate expiry = parseDate(document.getExpiresAt());
            if (expiry == null) {
                continue;
            }
            long daysLeft = ChronoUnit.DAYS.between(today, expiry);
            String bucket;
            if (daysLeft < 0) {
                bucket = "EXPIRED";
                expired++;
            } else if (daysLeft <= 7) {
                bucket = "DUE_7";
                due7++;
            } else if (daysLeft <= 30) {
                bucket = "DUE_30";
                due30++;
            } else {
                bucket = "DUE_60";
                due60++;
            }
            rows.add(new DocumentExpiryRowDTO(
                    DocumentServiceImpl.toDTO(document, profiles.get(document.getEmployeeId())),
                    daysLeft, bucket));
        }
        return new DocumentExpirySummaryDTO(expired, due7, due30, due60, rows);
    }

    @Override
    @Transactional
    public DocumentExpiryReminderResult sendReminders(
            DocumentActorContext ctx, DocumentExpiryReminderRequest request) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        if (!DocumentServiceImpl.hasPermission(ctx, "documents:write")) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You need documents:write to send expiry reminders.");
        }
        int window = request == null || request.days() == null || request.days() < 1
                ? 30 : Math.min(request.days(), 365);
        List<Document> documents = new ArrayList<>();
        if (request != null && request.documentIds() != null && !request.documentIds().isEmpty()) {
            for (String id : request.documentIds()) {
                if (id == null || id.isBlank()) {
                    continue;
                }
                documentRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                        .filter(document -> DocumentServiceImpl.canAccessDocument(
                                ctx, document.getEmployeeId(), document.getVisibility()))
                        .ifPresent(documents::add);
            }
        } else {
            documents = scanExpiring(ctx, tenantId, window);
        }

        EmployeeNotificationPort notifications = notificationPortProvider == null
                ? null : notificationPortProvider.getIfAvailable();
        int notified = 0;
        List<String> skipped = new ArrayList<>();
        for (Document document : documents) {
            if (document.getEmployeeId() == null || document.getEmployeeId().isBlank() || notifications == null) {
                skipped.add(document.getId());
                continue;
            }
            try {
                notifications.notifyEmployee(new EmployeeNotification(
                        tenantId,
                        document.getEmployeeId(),
                        "Document expiring soon",
                        "\"" + document.getName() + "\" expires on "
                                + (document.getExpiresAt() == null ? "an unknown date" : document.getExpiresAt())
                                + ". Upload the latest copy to HR.",
                        "DOCUMENTS",
                        "#/app/documents"));
                notified++;
            } catch (RuntimeException e) {
                skipped.add(document.getId());
            }
        }
        return new DocumentExpiryReminderResult(notified, skipped.size(), skipped);
    }

    private List<Document> scanExpiring(DocumentActorContext ctx, String tenantId, int window) {
        String expiringThrough = TenantDates.today(tenantId).plusDays(window).toString();
        Page<Document> page = documentRepository.findVisibleByFilters(
                tenantId, null, null, null, ctx.employeeId(), true,
                DocumentServiceImpl.hasPermission(ctx, "documents:write")
                        || DocumentServiceImpl.hasPermission(ctx, "employees:write")
                        || DocumentServiceImpl.hasPermission(ctx, "org:write"),
                DocumentServiceImpl.hasPermission(ctx, "payroll:read_all")
                        || DocumentServiceImpl.hasPermission(ctx, "employees:read_salary"),
                DocumentServiceImpl.hasPermission(ctx, "attendance:read_all")
                        || DocumentServiceImpl.hasPermission(ctx, "leave:approve")
                        || DocumentServiceImpl.hasPermission(ctx, "performance:read_all"),
                expiringThrough,
                PageRequest.of(0, MAX_SCAN));
        return page == null || page.getContent() == null ? List.of() : page.getContent();
    }

    private Map<String, EmployeeProfilePort.EmployeeProfile> profiles(String tenantId, List<Document> documents) {
        EmployeeProfilePort port = profilePortProvider == null ? null : profilePortProvider.getIfAvailable();
        if (port == null || documents == null || documents.isEmpty()) {
            return Map.of();
        }
        List<String> ids = documents.stream()
                .map(Document::getEmployeeId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, EmployeeProfilePort.EmployeeProfile> found = port.profilesById(tenantId, ids);
            return found == null ? Map.of() : new LinkedHashMap<>(found);
        } catch (RuntimeException ignored) {
            return Map.of();
        }
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
