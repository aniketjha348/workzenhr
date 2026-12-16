package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link PlatformAuditLogService} implementation  -  port of
 * {@code platform-audit-log.service.server.ts}: contains-search over
 * summary/action, actor-email contains-filter, newest first, paged.
 * The page/pageSize clamping mirrors the controller/TS zod bounds
 * (page >= 1, pageSize 1..100, default 15) defensively.
 */
@Service
@Transactional(readOnly = true)
public class PlatformAuditLogServiceImpl implements PlatformAuditLogService {

    private final PlatformAuditLogRepository platformAuditLogRepository;

    public PlatformAuditLogServiceImpl(PlatformAuditLogRepository platformAuditLogRepository) {
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    @Override
    public ListResponseDto<AuditLogDto> listPlatformAuditLogs(PlatformAuditLogListQueryDto query) {
        int page = Math.max(query == null ? 1 : query.page(), 1);
        int rawPageSize = query == null ? 15 : query.pageSize();
        int pageSize = rawPageSize <= 0 ? 15 : Math.min(rawPageSize, 100);
        String searchPattern = pattern(query == null ? null : query.search());
        String actorPattern = pattern(query == null ? null : query.actor());

        PageRequest pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PlatformAuditLog> result = platformAuditLogRepository
                .findBySearchAndActorPattern(searchPattern, actorPattern, pageable);
        List<AuditLogDto> rows = result.getContent().stream()
                .map(PlatformAdminDtos::toAuditLogDto).toList();
        return new ListResponseDto<>(rows, result.getTotalElements(), page, pageSize);
    }

    private static String pattern(String value) {
        String trimmed = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? "%" : "%" + trimmed + "%";
    }
}
