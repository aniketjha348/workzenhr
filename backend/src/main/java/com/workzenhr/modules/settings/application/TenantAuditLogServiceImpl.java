package com.workzenhr.modules.settings.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.settings.domain.TenantAuditLog;
import com.workzenhr.modules.settings.infrastructure.TenantAuditLogRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link TenantAuditLogService} — port of TS
 * {@code audit-log.service.server} ({@code listTenantAuditLogs}).
 *
 * <p>Listing is always tenant-scoped to the actor tenant id, newest first
 * ({@code createdAt desc} via the supplied {@link Pageable}), with paging
 * clamped exactly as the TS {@code AuditLogListQuerySchema}: page minimum 1
 * (default 1), pageSize 1..100 (default 20 when absent/non-positive, clamped
 * to 100 above). A non-blank search (trimmed, as in the TS schema) delegates
 * to the case-insensitive repository search over summary/action/actorEmail;
 * a blank search uses the plain tenant-scoped page. The {@code audit:read}
 * gate stays with the API/foundation layer per the service contract.
 */
@Service
@Transactional(readOnly = true)
public class TenantAuditLogServiceImpl implements TenantAuditLogService {

    private final TenantAuditLogRepository tenantAuditLogRepository;

    public TenantAuditLogServiceImpl(TenantAuditLogRepository tenantAuditLogRepository) {
        this.tenantAuditLogRepository =
                Objects.requireNonNull(tenantAuditLogRepository, "tenantAuditLogRepository must not be null");
    }

    @Override
    public AuditLogListDto listTenantAuditLogs(AuditLogActorContext context, AuditLogListQuery query) {
        String tenantId = requireTenantId(context);
        int page = query == null ? 1 : Math.max(1, query.page());
        int pageSize = query == null || query.pageSize() <= 0 ? 20 : Math.min(query.pageSize(), 100);
        String search = query == null || query.search() == null ? "" : query.search().trim();

        Pageable pageable =
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<TenantAuditLog> result = search.isEmpty()
                ? tenantAuditLogRepository.findByTenantId(tenantId, pageable)
                : tenantAuditLogRepository.searchByTenantId(tenantId, search, pageable);

        List<AuditLogDto> rows = result == null || result.getContent() == null
                ? List.of()
                : result.getContent().stream()
                        .filter(Objects::nonNull)
                        .map(TenantAuditLogServiceImpl::toDto)
                        .toList();
        long total = result == null ? 0 : result.getTotalElements();
        return new AuditLogListDto(rows, total, page, pageSize);
    }

    private static AuditLogDto toDto(TenantAuditLog log) {
        return new AuditLogDto(
                log.getId(),
                log.getActorEmail(),
                log.getActorRole(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getSummary(),
                log.getCreatedAt());
    }

    private static String requireTenantId(AuditLogActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }
}
