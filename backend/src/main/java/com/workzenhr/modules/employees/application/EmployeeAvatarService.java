package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/**
 * Self-profile and HR-managed employee photo storage using {@link ObjectStoragePort}.
 * Validates size (&le; 2 MB), MIME allowlist, and magic bytes (PNG/JPEG/WebP).
 */
@Service
public class EmployeeAvatarService {

    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

    private final EmployeeRepository employeeRepository;
    private final ObjectStoragePort storagePort;

    public EmployeeAvatarService(EmployeeRepository employeeRepository, ObjectStoragePort storagePort) {
        this.employeeRepository = employeeRepository;
        this.storagePort = storagePort;
    }

    public record AvatarBinary(byte[] bytes, String contentType) {
    }

    @Transactional(readOnly = true)
    public EmployeeAvatarDto getMeta(EmployeeActorContext ctx, String employeeId, boolean selfRoute) {
        Employee emp = requireEmployee(ctx, employeeId);
        return toDto(emp, selfRoute);
    }

    @Transactional
    public EmployeeAvatarDto upload(EmployeeActorContext ctx, String employeeId, byte[] bytes,
                                    String contentType, String originalFilename, boolean selfRoute) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee emp = requireEmployee(ctx, employeeId);

        if (bytes == null || bytes.length == 0) {
            throw new BusinessException("Image file is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new BusinessException("Profile photo must be 2 MB or smaller.");
        }
        String normalizedType = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
        if (!ALLOWED_TYPES.contains(normalizedType)) {
            throw new BusinessException("Only PNG, JPEG, or WebP images are allowed.");
        }
        String detected = detectImageType(bytes);
        if (detected == null || !detected.equals(normalizedType)) {
            throw new BusinessException("Image contents do not match the declared file type.");
        }

        String safeName = sanitizeFilename(originalFilename, detected);
        String key = storagePort.generateKey(tenantId, "avatar-" + safeName);
        String previousKey = emp.getAvatarKey();

        storagePort.put(key, bytes, detected);
        emp.setAvatarKey(key);
        emp.setAvatarContentType(detected);
        emp.setAvatarUpdatedAt(Instant.now());
        emp.setUpdatedAt(Instant.now());
        employeeRepository.save(emp);

        if (previousKey != null && !previousKey.isBlank() && !previousKey.equals(key)) {
            storagePort.delete(previousKey);
        }
        return toDto(emp, selfRoute);
    }

    @Transactional(readOnly = true)
    public AvatarBinary read(EmployeeActorContext ctx, String employeeId) {
        Employee emp = requireEmployee(ctx, employeeId);
        if (emp.getAvatarKey() == null || emp.getAvatarKey().isBlank()) {
            throw new BusinessException("Profile photo not found.", 404, "NOT_FOUND");
        }
        byte[] bytes = storagePort.get(emp.getAvatarKey());
        String ct = emp.getAvatarContentType() != null ? emp.getAvatarContentType() : "image/png";
        return new AvatarBinary(bytes, ct);
    }

    @Transactional
    public EmployeeAvatarDto delete(EmployeeActorContext ctx, String employeeId, boolean selfRoute) {
        Employee emp = requireEmployee(ctx, employeeId);
        String previousKey = emp.getAvatarKey();
        emp.setAvatarKey(null);
        emp.setAvatarContentType(null);
        emp.setAvatarUpdatedAt(null);
        emp.setUpdatedAt(Instant.now());
        employeeRepository.save(emp);
        if (previousKey != null && !previousKey.isBlank()) {
            storagePort.delete(previousKey);
        }
        return toDto(emp, selfRoute);
    }

    private Employee requireEmployee(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("No employee profile is linked to this account.", 404, "NOT_FOUND");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId.trim(), tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found.", 404, "NOT_FOUND"));
    }

    private static EmployeeAvatarDto toDto(Employee emp, boolean selfRoute) {
        boolean has = emp.getAvatarKey() != null && !emp.getAvatarKey().isBlank();
        String updatedAt = emp.getAvatarUpdatedAt() == null ? null : emp.getAvatarUpdatedAt().toString();
        String version = emp.getAvatarUpdatedAt() == null ? "" : "?v=" + emp.getAvatarUpdatedAt().toEpochMilli();
        String url = has
                ? (selfRoute
                    ? "/api/v1/tenant/employees/me/avatar" + version
                    : "/api/v1/tenant/employees/" + emp.getId() + "/avatar" + version)
                : null;
        return new EmployeeAvatarDto(has, emp.getAvatarContentType(), updatedAt, url);
    }

    private static String sanitizeFilename(String original, String mimeType) {
        String ext = switch (mimeType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
        if (original == null || original.isBlank()) {
            return "photo" + ext;
        }
        String base = original.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (base.length() > 40) {
            base = base.substring(base.length() - 40);
        }
        return base.endsWith(ext) ? base : base + ext;
    }

    /** Validates file signature bytes so spoofed extensions/MIME headers are rejected. */
    private static String detectImageType(byte[] b) {
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        if (b.length >= 3
                && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
