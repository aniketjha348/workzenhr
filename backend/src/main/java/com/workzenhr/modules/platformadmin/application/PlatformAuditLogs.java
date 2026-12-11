package com.workzenhr.modules.platformadmin.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Package-private PlatformAuditLog writer shared by the platformadmin
 * services (TS {@code writePlatformAudit}). Append-only: every mutating
 * service writes exactly one row per audited action, mirroring the TS
 * summaries/actions. {@code metadata} is a JSON string (or {@code null}).
 */
final class PlatformAuditLogs {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PlatformAuditLogs() {
    }

    static void write(PlatformAuditLogRepository repository,
                      PlatformActorContextDto actor,
                      String action,
                      String entityType,
                      String entityId,
                      String summary,
                      String metadata,
                      String ip) {
        PlatformAuditLog log = new PlatformAuditLog();
        log.setActorId(actor != null ? actor.actorId() : null);
        log.setActorEmail(actor != null && actor.actorEmail() != null && !actor.actorEmail().isBlank()
                ? actor.actorEmail() : "system");
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setSummary(summary);
        log.setMetadata(metadata);
        log.setIp(ip);
        log.setCreatedAt(Instant.now());
        repository.save(log);
    }

    /** Serializes audit metadata entries to a JSON object string (null-safe). */
    static String metadata(Map<String, Object> entries) {
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(new LinkedHashMap<>(entries));
        } catch (JsonProcessingException ex) {
            return null;
        }
    }
}
