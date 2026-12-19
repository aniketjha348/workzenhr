package com.workzenhr.modules.assets.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.assets.domain.Asset;
import com.workzenhr.modules.assets.domain.AssetAssignment;
import com.workzenhr.modules.assets.domain.AssetCategory;
import com.workzenhr.modules.assets.domain.AssetReturnCondition;
import com.workzenhr.modules.assets.domain.AssetStatus;
import com.workzenhr.modules.assets.infrastructure.AssetAssignmentRepository;
import com.workzenhr.modules.assets.infrastructure.AssetRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Implementation of {@link AssetService} — port of TS
 * {@code asset-crud.service.server.ts} + {@code asset-allocation.service.server.ts}.
 *
 * <p>Mirrored TS rules: every read is tenant-scoped and hides soft-deleted rows;
 * list filters on status/category and a case-insensitive {@code q} over
 * name/serial/make/model (PostgreSQL lower-LIKE, not case-sensitive LIKE), newest
 * first; serial numbers are unique per tenant among live assets (409); create
 * defaults category to {@code LAPTOP} and status to {@code AVAILABLE};
 * PATCH treats an absent field as unchanged and an empty string as
 * clear-to-null, and {@code status} may only be used to {@code RETIRE} an
 * {@code AVAILABLE} asset; DELETE is a soft delete blocked while an assignment is
 * open; allocate flips {@code AVAILABLE -> ASSIGNED} and opens an assignment;
 * return closes the open assignment and re-opens the asset on {@code GOOD} while
 * {@code DAMAGED}/{@code LOST} retire it. Every state flip is a status-guarded
 * repository write, so a lost race is a CONFLICT rather than an overwrite.
 *
 * <p>Pagination defaults: {@code page=1}, {@code pageSize=20}, capped at 100 —
 * the TS schema's limits, applied here because the Java query record leaves them
 * nullable.
 *
 * <p>Cross-module facts come from optional foundation ports (never fabricated):
 * {@code EmployeeProfilePort} validates {@code allocateAsset} (unknown employee
 * → 404, {@code EXITED} → 409) and fills {@code assignedToName} (null when the
 * port is absent or the employee is unknown); {@code TenantAuditPort} records the
 * asset lifecycle audits. Tenant RLS is enforced by the transaction manager.
 * Still deferred: employee-scoped notification writes.
 */
@Service
@Transactional(readOnly = true)
public class AssetServiceImpl implements AssetService {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String SYSTEM_ACTOR = "system";

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private final AssetRepository assetRepository;
    private final AssetAssignmentRepository assetAssignmentRepository;
    private final TenantAuditPort tenantAuditPort;
    /** Optional employees-module profile facts: holder name + allocate-time employee validation. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    private com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String holderName(com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile) {
        return profile == null || profile.displayName() == null || profile.displayName().isBlank()
                ? null : profile.displayName();
    }

    /** Legacy/unit-test constructor: no audit sink wired. */
    public AssetServiceImpl(AssetRepository assetRepository,
                            AssetAssignmentRepository assetAssignmentRepository) {
        this(assetRepository, assetAssignmentRepository, null);
    }

    @Autowired
    public AssetServiceImpl(AssetRepository assetRepository,
                            AssetAssignmentRepository assetAssignmentRepository,
                            TenantAuditPort tenantAuditPort) {
        this.assetRepository = assetRepository;
        this.assetAssignmentRepository = assetAssignmentRepository;
        this.tenantAuditPort = tenantAuditPort;
    }

    @Override
    public AssetListResponse listAssets(AssetActorContext ctx, AssetListQuery query) {
        String tenantId = requireTenant(ctx);
        AssetListQuery filters = query == null
                ? new AssetListQuery(null, null, null, null, null)
                : query;
        int page = filters.page() == null ? DEFAULT_PAGE : Math.max(1, filters.page());
        int pageSize = filters.pageSize() == null
                ? DEFAULT_PAGE_SIZE
                : Math.min(MAX_PAGE_SIZE, Math.max(1, filters.pageSize()));

        Pageable pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        // Employee 360°: ?employeeId= narrows to assets currently held by that
        // employee (open assignments). Null = no narrowing.
        java.util.Set<String> employeeAssetIds = null;
        String employeeIdFilter = trimToNull(filters.employeeId());
        if (employeeIdFilter != null) {
            employeeAssetIds = assetAssignmentRepository
                    .findByTenantIdAndEmployeeIdAndReturnedAtIsNull(tenantId, employeeIdFilter).stream()
                    .filter(a -> a != null && a.getAssetId() != null && !a.getAssetId().isBlank())
                    .map(AssetAssignment::getAssetId)
                    .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        }
        Page<Asset> found = assetRepository.findAll(listSpecification(tenantId, filters, employeeAssetIds), pageable);

        Map<String, AssetAssignment> openByAsset = openAssignments(
                tenantId, found.getContent().stream().map(Asset::getId).toList());
        Map<String, Long> counts = assignmentCounts(
                tenantId, found.getContent().stream().map(Asset::getId).toList());

        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                java.util.Map.of();
        if (employeeProfilePort != null) {
            java.util.List<String> holderIds = openByAsset.values().stream()
                    .map(AssetAssignment::getEmployeeId)
                    .filter(id -> id != null && !id.isBlank())
                    .distinct()
                    .toList();
            if (!holderIds.isEmpty()) {
                try {
                    java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> got =
                            employeeProfilePort.profilesById(tenantId, holderIds);
                    if (got != null) {
                        profiles = got;
                    }
                } catch (RuntimeException ignored) {
                    // Enrichment only.
                }
            }
        }
        final java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profileMap =
                profiles;
        List<AssetDTO> rows = found.getContent().stream()
                .map(asset -> {
                    AssetAssignment open = openByAsset.get(asset.getId());
                    String name = open == null || open.getEmployeeId() == null
                            ? null : holderName(profileMap.get(open.getEmployeeId()));
                    return toDto(asset, open, counts.getOrDefault(asset.getId(), 0L), name);
                })
                .toList();
        return new AssetListResponse(rows, found.getTotalElements(), page, pageSize);
    }

    @Override
    @Transactional
    public AssetDTO createAsset(AssetActorContext ctx, AssetCreateRequest request) {
        String tenantId = requireTenant(ctx);
        String name = trimToNull(request.name());
        if (name == null) {
            throw validation("Asset name is required.");
        }
        String serial = trimToNull(request.serialNumber());
        if (serial != null && assetRepository
                .existsByTenantIdAndSerialNumberIgnoreCaseAndDeletedAtIsNull(tenantId, serial)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "An asset with this serial number already exists.");
        }
        BigDecimal value = request.value();
        if (value != null && value.signum() < 0) {
            throw validation("Asset value cannot be negative.");
        }

        Asset asset = new Asset();
        asset.setTenantId(tenantId);
        asset.setName(name);
        asset.setCategory(request.category() == null ? AssetCategory.LAPTOP : request.category());
        asset.setSerialNumber(serial);
        asset.setMake(trimToNull(request.make()));
        asset.setModel(trimToNull(request.model()));
        asset.setPurchaseDate(parseDate(request.purchaseDate()));
        asset.setValue(value);
        asset.setStatus(AssetStatus.AVAILABLE);
        asset.setNotes(trimToNull(request.notes()));

        Asset saved = assetRepository.save(asset);
        audit(ctx, "asset.created", saved, "Created asset " + saved.getName());
        return toDto(saved, null, 0L);
    }

    @Override
    @Transactional
    public AssetDTO patchAsset(AssetActorContext ctx, String id, AssetPatchRequest request) {
        String tenantId = requireTenant(ctx);
        Asset asset = findLive(tenantId, id);

        if (request.status() != null) {
            if (request.status() != AssetStatus.RETIRED) {
                throw validation("Only RETIRED is accepted as an asset status change.");
            }
            int retired = assetRepository.transitionStatus(
                    asset.getId(), tenantId, AssetStatus.AVAILABLE, AssetStatus.RETIRED);
            if (retired == 0) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Only an available asset can be retired.");
            }
            asset = findLive(tenantId, id);
        }

        if (request.name() != null) {
            String name = trimToNull(request.name());
            if (name == null) {
                throw validation("Asset name cannot be blank.");
            }
            asset.setName(name);
        }
        if (request.category() != null) {
            asset.setCategory(request.category());
        }
        if (request.serialNumber() != null) {
            String serial = trimToNull(request.serialNumber());
            if (serial != null
                    && !serial.equalsIgnoreCase(trimToNull(asset.getSerialNumber()))
                    && assetRepository.existsByTenantIdAndSerialNumberIgnoreCaseAndDeletedAtIsNull(tenantId, serial)) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "An asset with this serial number already exists.");
            }
            asset.setSerialNumber(serial);
        }
        if (request.make() != null) {
            asset.setMake(trimToNull(request.make()));
        }
        if (request.model() != null) {
            asset.setModel(trimToNull(request.model()));
        }
        if (request.notes() != null) {
            asset.setNotes(trimToNull(request.notes()));
        }
        if (request.purchaseDate() != null) {
            asset.setPurchaseDate(parseDate(request.purchaseDate()));
        }
        if (request.value() != null) {
            if (request.value().signum() < 0) {
                throw validation("Asset value cannot be negative.");
            }
            asset.setValue(request.value());
        }

        Asset saved = assetRepository.save(asset);
        audit(ctx, request.status() != null ? "asset.retired" : "asset.updated", saved,
                "Updated asset " + saved.getName());
        return toDto(saved,
                assetAssignmentRepository
                        .findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(tenantId, saved.getId())
                        .orElse(null),
                assetAssignmentRepository.countByTenantIdAndAssetId(tenantId, saved.getId()));
    }

    @Override
    @Transactional
    public void deleteAsset(AssetActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        Asset asset = findLive(tenantId, id);
        if (assetAssignmentRepository
                .findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(tenantId, asset.getId())
                .isPresent()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Return the asset before deleting it.");
        }
        if (assetRepository.softDelete(asset.getId(), tenantId) == 0) {
            throw notFound();
        }
        audit(ctx, "asset.deleted", asset, "Deleted asset " + asset.getName());
    }

    @Override
    @Transactional
    public AssetDTO allocateAsset(AssetActorContext ctx, String id, AssetAllocateRequest request) {
        String tenantId = requireTenant(ctx);
        Asset asset = findLive(tenantId, id);
        String employeeId = trimToNull(request.employeeId());
        if (employeeId == null) {
            throw validation("Employee is required.");
        }
        // Employees-module validation (TS parity): unknown employee is 404,
        // an EXITED employee cannot receive assets (409). Skipped only when no
        // employees adapter is wired (plain unit-test construction).
        if (employeeProfilePort != null) {
            com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile holder =
                    profile(tenantId, employeeId);
            if (holder == null) {
                throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found.");
            }
            if ("EXITED".equalsIgnoreCase(holder.employmentStatus())) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Cannot allocate an asset to an exited employee.");
            }
        }
        if (assetRepository.transitionStatus(
                asset.getId(), tenantId, AssetStatus.AVAILABLE, AssetStatus.ASSIGNED) == 0) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only an available asset can be allocated.");
        }

        AssetAssignment assignment = new AssetAssignment();
        assignment.setTenantId(tenantId);
        assignment.setAssetId(asset.getId());
        assignment.setEmployeeId(employeeId);
        assignment.setAssignedAt(LocalDateTime.now());
        assignment.setAssignedBy(trimToNull(ctx.actorEmail()) == null
                ? SYSTEM_ACTOR
                : trimToNull(ctx.actorEmail()));
        assignment.setNote(trimToNull(request.note()));
        assetAssignmentRepository.save(assignment);

        Asset reloaded = findLive(tenantId, id);
        audit(ctx, "asset.allocated", reloaded, "Allocated asset " + reloaded.getName() + " to " + employeeId);
        return toDto(reloaded, assignment,
                assetAssignmentRepository.countByTenantIdAndAssetId(tenantId, id),
                holderName(profile(tenantId, employeeId)));
    }

    @Override
    @Transactional
    public AssetDTO returnAsset(AssetActorContext ctx, String id, AssetReturnRequest request) {
        String tenantId = requireTenant(ctx);
        Asset asset = findLive(tenantId, id);
        AssetAssignment open = assetAssignmentRepository
                .findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(tenantId, asset.getId())
                .orElseThrow(() -> new BusinessException(ErrorCodes.CONFLICT, 409,
                        "This asset has no active assignment."));

        String note = trimToNull(request.note());
        int closed = assetAssignmentRepository.close(
                open.getId(), tenantId, LocalDateTime.now(), request.condition(),
                note != null ? note : open.getNote());
        if (closed == 0) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This asset has no active assignment.");
        }

        AssetStatus next = request.condition() == AssetReturnCondition.GOOD
                ? AssetStatus.AVAILABLE
                : AssetStatus.RETIRED;
        if (assetRepository.transitionStatus(asset.getId(), tenantId, AssetStatus.ASSIGNED, next) == 0) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "The asset status changed while the return was being recorded.");
        }

        Asset returned = findLive(tenantId, id);
        audit(ctx, "asset.returned", returned, "Returned asset " + returned.getName());
        return toDto(returned, null,
                assetAssignmentRepository.countByTenantIdAndAssetId(tenantId, id));
    }

    private Specification<Asset> listSpecification(String tenantId, AssetListQuery filters,
                                                   java.util.Set<String> employeeAssetIds) {
        String term = trimToNull(filters.q());
        String pattern = term == null ? null : "%" + term.toLowerCase(Locale.ROOT) + "%";
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));
            predicates.add(cb.isNull(root.get("deletedAt")));
            if (filters.status() != null) {
                predicates.add(cb.equal(root.get("status"), filters.status()));
            }
            if (filters.category() != null) {
                predicates.add(cb.equal(root.get("category"), filters.category()));
            }
            if (employeeAssetIds != null) {
                if (employeeAssetIds.isEmpty()) {
                    predicates.add(cb.disjunction());
                } else {
                    predicates.add(root.get("id").in(employeeAssetIds));
                }
            }
            if (pattern != null) {
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("serialNumber")), pattern),
                        cb.like(cb.lower(root.get("make")), pattern),
                        cb.like(cb.lower(root.get("model")), pattern)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Map<String, AssetAssignment> openAssignments(String tenantId, List<String> assetIds) {
        Map<String, AssetAssignment> open = new HashMap<>();
        for (AssetAssignment assignment : assignmentsOf(tenantId, assetIds)) {
            if (assignment.getReturnedAt() == null) {
                open.putIfAbsent(assignment.getAssetId(), assignment);
            }
        }
        return open;
    }

    private Map<String, Long> assignmentCounts(String tenantId, List<String> assetIds) {
        Map<String, Long> counts = new HashMap<>();
        for (AssetAssignment assignment : assignmentsOf(tenantId, assetIds)) {
            counts.merge(assignment.getAssetId(), 1L, Long::sum);
        }
        return counts;
    }

    private List<AssetAssignment> assignmentsOf(String tenantId, List<String> assetIds) {
        if (assetIds.isEmpty()) {
            return List.of();
        }
        return assetAssignmentRepository.findByTenantIdAndAssetIdInOrderByAssignedAtDesc(tenantId, assetIds);
    }

    private Asset findLive(String tenantId, String id) {
        return assetRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(AssetServiceImpl::notFound);
    }

    private static AssetDTO toDto(Asset asset, AssetAssignment open, long assignmentCount) {
        return toDto(asset, open, assignmentCount, null);
    }

    private static AssetDTO toDto(Asset asset, AssetAssignment open, long assignmentCount,
                                  String assignedToName) {
        return new AssetDTO(
                asset.getId(),
                asset.getName(),
                asset.getCategory(),
                asset.getSerialNumber(),
                asset.getMake(),
                asset.getModel(),
                asset.getPurchaseDate() == null ? null : asset.getPurchaseDate().toString(),
                asset.getValue(),
                asset.getStatus(),
                asset.getNotes(),
                open == null ? null : open.getEmployeeId(),
                open == null ? null : assignedToName,
                open == null || open.getAssignedAt() == null
                        ? null
                        : open.getAssignedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                assignmentCount);
    }

    /**
     * Best-effort audit trail ({@code assets.created/updated/retired/deleted/
     * allocated/returned}). A failed audit write must never undo a completed
     * asset mutation, matching the {@code TenantAuditPort} callers elsewhere.
     */
    private void audit(AssetActorContext ctx, String action, Asset asset, String summary) {
        if (tenantAuditPort == null || ctx == null || asset == null) {
            return;
        }
        try {
            tenantAuditPort.write(ctx.tenantId(), ctx.actorEmail(), ctx.actorRole(), action,
                    "ASSET", asset.getId(), summary, null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort; the mutation already succeeded.
        }
    }

    private static String requireTenant(AssetActorContext ctx) {
        String tenantId = ctx == null ? null : trimToNull(ctx.tenantId());
        if (tenantId == null) {
            throw validation("Tenant is required.");
        }
        return tenantId;
    }

    /** Strict {@code YYYY-MM-DD}: rejects impossible calendar dates such as 2026-02-30. */
    private static LocalDate parseDate(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed, DATE_FORMAT);
        } catch (DateTimeParseException ex) {
            throw validation("Purchase date must be a valid YYYY-MM-DD date.");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, "Asset not found.");
    }
}
