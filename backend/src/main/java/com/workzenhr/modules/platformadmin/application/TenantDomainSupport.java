package com.workzenhr.modules.platformadmin.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.domain.PlatformSetting;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.util.Locale;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

/**
 * Custom-domain policy formerly inline in {@code TenantServiceImpl}: hostname
 * normalization, platform-domain/clash usability checks (reading the
 * {@code baseDomain} platform setting), and the DNS TXT verification lookup
 * (expected token = tenant id).
 *
 * <p>Plain package-private helper, no Spring proxy / no {@code @Transactional}:
 * invoked from the facade's transactional update/verify methods, so reads and
 * the clash check still run inside the caller's transaction.
 */
final class TenantDomainSupport {

    private static final String DEFAULT_BASE_DOMAIN = "workzenhr.example";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final TenantRepository tenantRepository;
    private final PlatformSettingRepository platformSettingRepository;

    TenantDomainSupport(TenantRepository tenantRepository,
                        PlatformSettingRepository platformSettingRepository) {
        this.tenantRepository = tenantRepository;
        this.platformSettingRepository = platformSettingRepository;
    }

    static String normalizeCustomDomain(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String domain = raw.trim().toLowerCase(Locale.ROOT);
        while (domain.endsWith(".")) {
            domain = domain.substring(0, domain.length() - 1);
        }
        if (!domain.matches("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$")) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Custom domain must be a bare hostname, e.g. hr.acme.example.");
        }
        return domain;
    }

    void assertDomainUsable(String domain, String tenantId) {
        String base = baseDomain().trim().toLowerCase(Locale.ROOT);
        if (!base.isBlank() && (domain.equals(base) || domain.endsWith("." + base))) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Custom domain cannot sit inside the platform domain; use the workspace address instead.");
        }
        tenantRepository.findFirstByCustomDomainIgnoreCaseAndIdNotAndStatusNot(
                        domain, tenantId, "DELETED")
                .ifPresent(clash -> {
                    throw new BusinessException(ErrorCodes.CONFLICT, 409,
                            "Another workspace already uses this custom domain.");
                });
    }

    /** DNS TXT lookup for {@code expectedToken} at {@code domain}; false on any naming failure. */
    boolean txtRecordMatches(String domain, String expectedToken) {
        boolean found;
        try {
            DirContext ctx = new InitialDirContext();
            try {
                Attributes attrs = ctx.getAttributes("dns:/" + domain.trim().toLowerCase(Locale.ROOT), new String[] {"TXT"});
                found = false;
                Attribute attr = attrs == null ? null : attrs.get("TXT");
                if (attr != null) {
                    for (int i = 0; i < attr.size() && !found; i++) {
                        String value = String.valueOf(attr.get(i)).replace("\"", "").trim();
                        found = expectedToken.equals(value) || value.contains(expectedToken);
                    }
                }
            } finally {
                try { ctx.close(); } catch (Exception ignored) { /* close best-effort */ }
            }
        } catch (NamingException ex) {
            found = false;
        }
        return found;
    }

    private String baseDomain() {
        try {
            PlatformSetting row = platformSettingRepository.findByKey("baseDomain").orElse(null);
            if (row == null || row.getValue() == null || row.getValue().isBlank()) {
                return DEFAULT_BASE_DOMAIN;
            }
            JsonNode node = MAPPER.readTree(row.getValue());
            if (node != null && node.isTextual() && !node.asText().isBlank()) {
                return node.asText();
            }
            return DEFAULT_BASE_DOMAIN;
        } catch (Exception ex) {
            return DEFAULT_BASE_DOMAIN;
        }
    }
}
