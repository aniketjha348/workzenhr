package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.AudienceTarget;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Shared CUSTOM-audience rules for announcements and polls: normalize/validate
 * client targets, match them against the caller's org dimensions and map stored
 * rows to DTOs. Kept dependency-free so both services use exactly one rule set.
 */
final class AudienceTargets {

    static final int MAX_TARGETS = 20;

    private static final Set<String> TYPES = Set.of(
            AudienceTarget.TYPE_DEPARTMENT, AudienceTarget.TYPE_LOCATION, AudienceTarget.TYPE_DESIGNATION);

    private AudienceTargets() {
    }

    /** Validate, de-duplicate and cap the requested targets (order preserved). */
    static List<AudienceTargetInput> normalize(List<AudienceTargetInput> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<AudienceTargetInput> result = new ArrayList<>();
        for (AudienceTargetInput target : requested) {
            if (target == null || target.targetType() == null || target.targetId() == null) {
                throw validation("Each audience target needs a type and an id.");
            }
            String type = target.targetType().trim().toUpperCase(Locale.ROOT);
            String id = target.targetId().trim();
            if (!TYPES.contains(type)) {
                throw validation("Audience target type must be DEPARTMENT, LOCATION or DESIGNATION.");
            }
            if (id.isEmpty() || id.length() > 64) {
                throw validation("Audience target id is required (max 64 characters).");
            }
            if (seen.add(type + ":" + id)) {
                result.add(new AudienceTargetInput(type, id));
            }
        }
        if (result.size() > MAX_TARGETS) {
            throw validation("An audience can have at most " + MAX_TARGETS + " targets.");
        }
        return List.copyOf(result);
    }

    /** Replace the stored targets of one owner (delete-then-insert). */
    static void replace(String tenantId, String ownerType, String ownerId,
                        List<AudienceTargetInput> targets,
                        com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository repository) {
        repository.deleteByTenantIdAndOwnerTypeAndOwnerId(tenantId, ownerType, ownerId);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        List<AudienceTarget> rows = new ArrayList<>(targets.size());
        for (AudienceTargetInput target : targets) {
            AudienceTarget row = new AudienceTarget();
            row.setTenantId(tenantId);
            row.setOwnerType(ownerType);
            row.setOwnerId(ownerId);
            row.setTargetType(target.targetType());
            row.setTargetId(target.targetId());
            row.setCreatedAt(now);
            rows.add(row);
        }
        repository.saveAll(rows);
    }

    /** True when at least one stored target matches the caller's org dimensions. */
    static boolean matches(List<AudienceTarget> targets,
                           String departmentId, String locationId, String designationId) {
        if (targets == null) {
            return false;
        }
        for (AudienceTarget target : targets) {
            if (target == null) {
                continue;
            }
            String type = target.getTargetType();
            String id = target.getTargetId();
            if (id == null) {
                continue;
            }
            if (AudienceTarget.TYPE_DEPARTMENT.equals(type) && id.equals(departmentId)) {
                return true;
            }
            if (AudienceTarget.TYPE_LOCATION.equals(type) && id.equals(locationId)) {
                return true;
            }
            if (AudienceTarget.TYPE_DESIGNATION.equals(type) && id.equals(designationId)) {
                return true;
            }
        }
        return false;
    }

    static List<AudienceTargetDTO> toDTOs(List<AudienceTarget> targets) {
        if (targets == null || targets.isEmpty()) {
            return List.of();
        }
        return targets.stream()
                .map(target -> new AudienceTargetDTO(target.getTargetType(), target.getTargetId()))
                .toList();
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
