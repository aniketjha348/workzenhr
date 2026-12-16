package com.workzenhr.modules.platformadmin.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.domain.PlatformSetting;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link PlatformSettingsService} implementation  -  port of
 * {@code platform-settings.service.server.ts} + the settings cache/store in
 * {@code platform-settings.server.ts}.
 *
 * <p>Storage: one {@code PlatformSetting} row per slice key; {@code value} is
 * a JSON string. Scalars are JSON strings, nested slices JSON objects.
 * Reads merge stored rows over {@link #DEFAULTS} and return only the known
 * client-safe pick  -  unknown keys (which could carry secrets planted by a
 * compromised writer) are never echoed. Unparseable rows fall back to the
 * slice default instead of failing the console. The TS 15s in-memory cache
 * is not reproduced (correctness-neutral; reads hit the repository).
 *
 * <p>Patch semantics mirror TS {@code updateSettings}: only the allowed
 * top-level keys present (non-null) in the patch are upserted, each stored
 * as the slice JSON. Nested-slice fields omitted from a patch therefore
 * fall back to defaults on read (they are dropped from the stored JSON by
 * NON_NULL serialization), exactly as TS {@code {...defaults, ...parsed}}.
 * At least one slice must be present, and {@code demoRetention.mode} must be
 * ANONYMIZE|DELETE when supplied.
 */
@Service
@Transactional(readOnly = true)
public class PlatformSettingsServiceImpl implements PlatformSettingsService {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private static final PlatformSettingsDto DEFAULTS = new PlatformSettingsDto(
            "WorkZen HR",
            "support@workzenhr.example",
            "workzenhr.example",
            new PlatformSettingsDto.EmailSettingsDto("console", "no-reply@workzenhr.example", null, null),
            new PlatformSettingsDto.NotificationSettingsDto(true, true, false),
            defaultFeatures(),
            new PlatformSettingsDto.MaintenanceSettingsDto(false,
                    "We are performing scheduled maintenance. Please check back shortly."),
            new PlatformSettingsDto.DemoRetentionSettingsDto(true, 180, "ANONYMIZE"));

    private final PlatformSettingRepository platformSettingRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;

    public PlatformSettingsServiceImpl(PlatformSettingRepository platformSettingRepository,
                                       PlatformAuditLogRepository platformAuditLogRepository) {
        this.platformSettingRepository = platformSettingRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    private static Map<String, Boolean> defaultFeatures() {
        Map<String, Boolean> features = new LinkedHashMap<>();
        features.put("attendance", true);
        features.put("leave", true);
        features.put("payroll", true);
        features.put("recruitment", true);
        features.put("performance", true);
        features.put("documents", true);
        features.put("reports", true);
        return features;
    }

    @Override
    public PlatformSettingsResponseDto getPlatformSettings() {
        Map<String, String> rows = new LinkedHashMap<>();
        List<PlatformSetting> stored = platformSettingRepository.findAll();
        if (stored != null) {
            for (PlatformSetting row : stored) {
                if (row.getKey() != null) {
                    rows.put(row.getKey(), row.getValue());
                }
            }
        }

        PlatformSettingsDto.EmailSettingsDto email = parseEmail(rows.get("email"), DEFAULTS.email());
        PlatformSettingsDto.NotificationSettingsDto notifications =
                parseNotifications(rows.get("notifications"), DEFAULTS.notifications());
        Map<String, Boolean> features = parseFeatures(rows.get("features"), DEFAULTS.features());
        PlatformSettingsDto.MaintenanceSettingsDto maintenance =
                parseMaintenance(rows.get("maintenance"), DEFAULTS.maintenance());
        PlatformSettingsDto.DemoRetentionSettingsDto demoRetention =
                parseDemoRetention(rows.get("demoRetention"), DEFAULTS.demoRetention());

        PlatformSettingsDto settings = new PlatformSettingsDto(
                parseText(rows.get("platformName"), DEFAULTS.platformName()),
                parseText(rows.get("supportEmail"), DEFAULTS.supportEmail()),
                parseText(rows.get("baseDomain"), DEFAULTS.baseDomain()),
                email,
                notifications,
                features,
                maintenance,
                demoRetention);
        return new PlatformSettingsResponseDto(settings);
    }

    @Override
    @Transactional
    public PlatformSettingsResponseDto updatePlatformSettings(PlatformActorContextDto actor,
                                                              PlatformSettingsPatchDto patch,
                                                              String ip) {
        if (patch != null && patch.demoRetention() != null && patch.demoRetention().mode() != null
                && !"ANONYMIZE".equals(patch.demoRetention().mode())
                && !"DELETE".equals(patch.demoRetention().mode())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "demoRetention.mode must be ANONYMIZE or DELETE.");
        }

        List<Map.Entry<String, String>> upserts = new ArrayList<>();
        if (patch != null) {
            if (patch.platformName() != null) {
                upserts.add(Map.entry("platformName", toJson(patch.platformName())));
            }
            if (patch.supportEmail() != null) {
                upserts.add(Map.entry("supportEmail", toJson(patch.supportEmail())));
            }
            if (patch.baseDomain() != null) {
                upserts.add(Map.entry("baseDomain", toJson(patch.baseDomain())));
            }
            if (patch.email() != null) {
                Map<String, Object> email = new LinkedHashMap<>();
                putNonNull(email, "driver", patch.email().driver());
                putNonNull(email, "from", patch.email().from());
                putNonNull(email, "host", patch.email().host());
                putNonNull(email, "port", patch.email().port());
                upserts.add(Map.entry("email", toJson(email)));
            }
            if (patch.notifications() != null) {
                Map<String, Object> notifications = new LinkedHashMap<>();
                putNonNull(notifications, "leaveEmails", patch.notifications().leaveEmails());
                putNonNull(notifications, "payrollEmails", patch.notifications().payrollEmails());
                putNonNull(notifications, "weeklyDigest", patch.notifications().weeklyDigest());
                upserts.add(Map.entry("notifications", toJson(notifications)));
            }
            if (patch.features() != null) {
                upserts.add(Map.entry("features", toJson(new LinkedHashMap<>(patch.features()))));
            }
            if (patch.maintenance() != null) {
                Map<String, Object> maintenance = new LinkedHashMap<>();
                putNonNull(maintenance, "enabled", patch.maintenance().enabled());
                putNonNull(maintenance, "message", patch.maintenance().message());
                upserts.add(Map.entry("maintenance", toJson(maintenance)));
            }
            if (patch.demoRetention() != null) {
                Map<String, Object> retention = new LinkedHashMap<>();
                putNonNull(retention, "enabled", patch.demoRetention().enabled());
                putNonNull(retention, "retentionDays", patch.demoRetention().retentionDays());
                putNonNull(retention, "mode", patch.demoRetention().mode());
                upserts.add(Map.entry("demoRetention", toJson(retention)));
            }
        }
        if (upserts.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "At least one settings slice must be provided.");
        }

        String updatedById = actor == null ? null : actor.actorId();
        Instant now = Instant.now();
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, String> upsert : upserts) {
            String key = upsert.getKey();
            keys.add(key);
            PlatformSetting row = platformSettingRepository.findByKey(key).orElse(null);
            if (row == null) {
                row = new PlatformSetting();
                row.setKey(key);
            }
            row.setValue(upsert.getValue());
            row.setUpdatedById(updatedById);
            row.setUpdatedAt(now);
            platformSettingRepository.save(row);
        }

        PlatformAuditLogs.write(platformAuditLogRepository, actor, "platform.settings_updated",
                "PLATFORM_SETTINGS", null,
                "Platform settings updated (" + String.join(", ", keys) + ").",
                PlatformAuditLogs.metadata(Map.of("keys", String.join(", ", keys))), ip);
        return getPlatformSettings();
    }

    // -- stored-row parsing (merge over defaults, ignore unknown keys) ------

    private static JsonNode parseObject(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(raw);
            return node != null && node.isObject() ? node : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String parseText(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            JsonNode node = MAPPER.readTree(raw);
            if (node != null && node.isTextual() && !node.asText().isBlank()) {
                return node.asText();
            }
            return fallback;
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String textField(JsonNode object, String field, String fallback) {
        JsonNode value = object == null ? null : object.get(field);
        return value != null && value.isTextual() ? value.asText() : fallback;
    }

    private static Boolean boolField(JsonNode object, String field, Boolean fallback) {
        JsonNode value = object == null ? null : object.get(field);
        return value != null && value.isBoolean() ? value.booleanValue() : fallback;
    }

    private static PlatformSettingsDto.EmailSettingsDto parseEmail(
            String raw, PlatformSettingsDto.EmailSettingsDto fallback) {
        JsonNode node = parseObject(raw);
        if (node == null) {
            return fallback;
        }
        JsonNode port = node.get("port");
        Integer portValue = port != null && port.isIntegralNumber() ? port.intValue() : fallback.port();
        return new PlatformSettingsDto.EmailSettingsDto(
                textField(node, "driver", fallback.driver()),
                textField(node, "from", fallback.from()),
                textField(node, "host", fallback.host()),
                portValue);
    }

    private static PlatformSettingsDto.NotificationSettingsDto parseNotifications(
            String raw, PlatformSettingsDto.NotificationSettingsDto fallback) {
        JsonNode node = parseObject(raw);
        if (node == null) {
            return fallback;
        }
        return new PlatformSettingsDto.NotificationSettingsDto(
                boolField(node, "leaveEmails", fallback.leaveEmails()),
                boolField(node, "payrollEmails", fallback.payrollEmails()),
                boolField(node, "weeklyDigest", fallback.weeklyDigest()));
    }

    private static Map<String, Boolean> parseFeatures(String raw, Map<String, Boolean> fallback) {
        Map<String, Boolean> features = new LinkedHashMap<>(fallback);
        JsonNode node = parseObject(raw);
        if (node == null) {
            return features;
        }
        node.fields().forEachRemaining(entry -> {
            if (entry.getValue() != null && entry.getValue().isBoolean()) {
                features.put(entry.getKey(), entry.getValue().booleanValue());
            }
        });
        return features;
    }

    private static PlatformSettingsDto.MaintenanceSettingsDto parseMaintenance(
            String raw, PlatformSettingsDto.MaintenanceSettingsDto fallback) {
        JsonNode node = parseObject(raw);
        if (node == null) {
            return fallback;
        }
        return new PlatformSettingsDto.MaintenanceSettingsDto(
                boolField(node, "enabled", fallback.enabled()),
                textField(node, "message", fallback.message()));
    }

    private static PlatformSettingsDto.DemoRetentionSettingsDto parseDemoRetention(
            String raw, PlatformSettingsDto.DemoRetentionSettingsDto fallback) {
        JsonNode node = parseObject(raw);
        if (node == null) {
            return fallback;
        }
        JsonNode days = node.get("retentionDays");
        Integer retentionDays = days != null && days.isIntegralNumber()
                ? days.intValue() : fallback.retentionDays();
        return new PlatformSettingsDto.DemoRetentionSettingsDto(
                boolField(node, "enabled", fallback.enabled()),
                retentionDays,
                textField(node, "mode", fallback.mode()));
    }

    private static void putNonNull(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Settings slice could not be serialized.");
        }
    }
}
