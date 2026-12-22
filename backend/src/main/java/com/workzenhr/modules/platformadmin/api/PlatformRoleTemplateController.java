package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.PlatformRoleTemplate;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformRoleTemplateRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Platform role templates catalog (SUPPORT+ read, OPERATIONS+ write). */
@RestController
@RequestMapping("/api/v1/platform/role-templates")
public class PlatformRoleTemplateController {

    private final PlatformRoleTemplateRepository repo;

    public PlatformRoleTemplateController(PlatformRoleTemplateRepository repo) {
        this.repo = repo;
    }

    public record RoleTemplateDto(String id, String slug, String name, String description,
                                  String roleType, List<String> permissions, boolean isSystem, boolean isActive) {
    }

    public record RoleTemplateRequest(@NotBlank String name, String slug, String description,
                                      String roleType, List<String> permissions, Boolean isActive) {
    }

    @GetMapping
    public ApiResponse<List<RoleTemplateDto>> list() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(repo.findAllByOrderByIsSystemDescNameAsc().stream()
                .map(PlatformRoleTemplateController::toDto).toList());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<RoleTemplateDto>> create(@Valid @RequestBody RoleTemplateRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        String slug = toSlug(req.slug(), req.name());
        if (repo.existsBySlug(slug)) {
            throw new BusinessException("A role template with slug '" + slug + "' already exists.", 409, "CONFLICT");
        }
        PlatformRoleTemplate t = new PlatformRoleTemplate();
        Instant now = Instant.now();
        t.setSlug(slug);
        t.setSystem(false);
        applyFields(t, req);
        t.setCreatedAt(now);
        t.setUpdatedAt(now);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(repo.save(t))));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<RoleTemplateDto> update(@PathVariable String id, @Valid @RequestBody RoleTemplateRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformRoleTemplate t = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Role template not found.", 404, "NOT_FOUND"));
        applyFields(t, req);
        t.setUpdatedAt(Instant.now());
        return ApiResponse.ok(toDto(repo.save(t)));
    }

    @PostMapping("/{id}/duplicate")
    @Transactional
    public ResponseEntity<ApiResponse<RoleTemplateDto>> duplicate(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformRoleTemplate src = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Role template not found.", 404, "NOT_FOUND"));
        String baseSlug = src.getSlug() + "-copy";
        String candidate = baseSlug;
        int n = 2;
        while (repo.existsBySlug(candidate)) {
            candidate = baseSlug + "-" + n++;
        }
        PlatformRoleTemplate copy = new PlatformRoleTemplate();
        Instant now = Instant.now();
        copy.setSlug(candidate);
        copy.setName(src.getName() + " (Copy)");
        copy.setDescription(src.getDescription());
        copy.setRoleType(src.getRoleType());
        copy.setPermissionsCsv(src.getPermissionsCsv());
        copy.setSystem(false);
        copy.setActive(true);
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(repo.save(copy))));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformRoleTemplate t = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Role template not found.", 404, "NOT_FOUND"));
        if (t.isSystem()) {
            throw new BusinessException("System role templates cannot be deleted.", 409, "CONFLICT");
        }
        repo.delete(t);
        return ApiResponse.ok(Boolean.TRUE);
    }

    private static void applyFields(PlatformRoleTemplate t, RoleTemplateRequest req) {
        t.setName(req.name().trim());
        t.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().trim());
        t.setRoleType(req.roleType() == null || req.roleType().isBlank()
                ? "CUSTOM" : req.roleType().trim().toUpperCase(Locale.ROOT));
        t.setPermissionsCsv(req.permissions() == null ? "" : String.join(",", req.permissions().stream()
                .map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()));
        t.setActive(req.isActive() == null || req.isActive());
    }

    private static String toSlug(String raw, String fallbackName) {
        String source = raw != null && !raw.isBlank() ? raw : fallbackName;
        return source.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static RoleTemplateDto toDto(PlatformRoleTemplate t) {
        List<String> perms = t.getPermissionsCsv() == null || t.getPermissionsCsv().isBlank()
                ? List.of()
                : Arrays.stream(t.getPermissionsCsv().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new RoleTemplateDto(t.getId(), t.getSlug(), t.getName(), t.getDescription(),
                t.getRoleType(), perms, t.isSystem(), t.isActive());
    }
}
