package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Per-user account preferences (issue #49) for the signed-in tenant user.
 *
 * <p>Preferences live as opaque JSON text on {@code tenant_user.preferences}
 * (mirroring {@code NotificationPreference.prefs}). This service is the only
 * gatekeeper: reads drop unknown/malformed entries, writes reject unknown
 * keys and values, and a null/blank value removes a key. The allow-list is
 * deliberately small - only preferences the UI can actually honour:
 * {@code theme} (light | dark | system) and {@code language} (en | hi, the
 * i18n foundation from #43/#48).
 *
 * <p>Deliberately a plain package-private helper (not a Spring bean, not
 * {@code @Transactional}): {@code AuthServiceImpl} instantiates it and calls
 * it inside the request's existing transaction, like the other auth helpers.
 */
final class UserPreferencesService {

    static final String THEME = "theme";
    static final String LANGUAGE = "language";

    /** Key -> accepted values. Extend here as the UI gains real controls. */
    static final Map<String, Set<String>> ALLOWED = Map.of(
            THEME, Set.of("light", "dark", "system"),
            LANGUAGE, Set.of("en", "hi"));

    private final CurrentUserProvider currentUserProvider;
    private final TenantUserRepository tenantUserRepository;

    UserPreferencesService(CurrentUserProvider currentUserProvider,
                           TenantUserRepository tenantUserRepository) {
        this.currentUserProvider = currentUserProvider;
        this.tenantUserRepository = tenantUserRepository;
    }

    UserPreferencesResponse get() {
        return new UserPreferencesResponse(effective(requireUser().getPreferences()));
    }

    UserPreferencesResponse update(UpdateUserPreferencesRequest request) {
        if (request == null || request.preferences() == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "preferences are required.");
        }
        TenantUser user = requireUser();
        Map<String, String> merged = parseStored(user.getPreferences());
        for (Map.Entry<String, String> entry : request.preferences().entrySet()) {
            String key = entry.getKey();
            Set<String> allowed = key == null ? null : ALLOWED.get(key);
            if (allowed == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Unsupported preference: " + key);
            }
            String value = entry.getValue() == null ? "" : entry.getValue().trim();
            if (value.isEmpty()) {
                merged.remove(key);
            } else if (!allowed.contains(value)) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "Unsupported value for preference " + key + ": " + value);
            } else {
                merged.put(key, value);
            }
        }
        user.setPreferences(toJson(merged));
        tenantUserRepository.save(user);
        return new UserPreferencesResponse(effective(user.getPreferences()));
    }

    private TenantUser requireUser() {
        CurrentUser current = currentUserProvider.requireTenantUser();
        return tenantUserRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(current.userId(), current.tenantId())
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
    }

    /** Only allow-listed keys with allow-listed values survive a read. */
    private static Map<String, String> effective(String stored) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : parseStored(stored).entrySet()) {
            Set<String> allowed = ALLOWED.get(entry.getKey());
            if (allowed != null && allowed.contains(entry.getValue())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    // -- minimal {"key":"value"} JSON text handling -------------------------

    /** A decoded JSON string and the index just past its closing quote. */
    private record JsonString(String value, int next) {
    }

    /** Parses string-valued pairs; malformed fragments are skipped, never thrown. */
    static Map<String, String> parseStored(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json == null || json.isBlank()) {
            return out;
        }
        int i = 0;
        while (i < json.length()) {
            if (json.charAt(i) != '"') {
                i++;
                continue;
            }
            JsonString key = readString(json, i);
            if (key == null) {
                break;
            }
            i = key.next();
            while (i < json.length()
                    && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == ':')) {
                i++;
            }
            if (i >= json.length() || json.charAt(i) != '"') {
                continue;
            }
            JsonString value = readString(json, i);
            if (value == null) {
                break;
            }
            i = value.next();
            out.put(key.value(), value.value());
        }
        return out;
    }

    /** Reads a JSON string starting at {@code start} (which must be '"'). */
    private static JsonString readString(String json, int start) {
        StringBuilder sb = new StringBuilder();
        int i = start + 1;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                sb.append(json.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '"') {
                return new JsonString(sb.toString(), i + 1);
            }
            sb.append(c);
            i++;
        }
        return null;
    }

    static String toJson(Map<String, String> prefs) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : prefs.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escape(entry.getKey())).append("\":\"")
                    .append(escape(entry.getValue())).append('"');
        }
        return sb.append('}').toString();
    }

    private static String escape(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
