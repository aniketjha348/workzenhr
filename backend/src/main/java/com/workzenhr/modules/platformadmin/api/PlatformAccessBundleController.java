package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.PlatformAccessBundle;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAccessBundleRepository;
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

/** Platform access bundles catalog (SUPPORT+ read, OPERATIONS+ write). */
@RestController
@RequestMapping("/api/v1/platform/access-bundles")
public class PlatformAccessBundleController {

    private final PlatformAccessBundleRepository repo;

    public PlatformAccessBundleController(PlatformAccessBundleRepository repo) {
        this.repo = repo;
    }

    public record BundleDto(String id, String slug, String name, String description,
                            String category, List<String> modules, boolean isActive) {
    }

    public record BundleRequest(@NotBlank String name, String slug, String description,
                                String category, List<String> modules, Boolean isActive) {
    }

    @GetMapping
    public ApiResponse<List<BundleDto>> list() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(repo.findAllByOrderByCategoryAscNameAsc().stream()
                .map(PlatformAccessBundleController::toDto).toList());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<BundleDto>> create(@Valid @RequestBody BundleRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        String slug = toSlug(req.slug(), req.name());
        if (repo.existsBySlug(slug)) {
            throw new BusinessException("An access bundle with slug '" + slug + "' already exists.", 409, "CONFLICT");
        }
        PlatformAccessBundle b = new PlatformAccessBundle();
        Instant now = Instant.now();
        b.setSlug(slug);
        applyFields(b, req);
        b.setCreatedAt(now);
        b.setUpdatedAt(now);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(repo.save(b))));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<BundleDto> update(@PathVariable String id, @Valid @RequestBody BundleRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformAccessBundle b = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Access bundle not found.", 404, "NOT_FOUND"));
        applyFields(b, req);
        b.setUpdatedAt(Instant.now());
        return ApiResponse.ok(toDto(repo.save(b)));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformAccessBundle b = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Access bundle not found.", 404, "NOT_FOUND"));
        repo.delete(b);
        return ApiResponse.ok(Boolean.TRUE);
    }

    private static void applyFields(PlatformAccessBundle b, BundleRequest req) {
        b.setName(req.name().trim());
        b.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().trim());
        b.setCategory(req.category() == null || req.category().isBlank()
                ? "core" : req.category().trim().toLowerCase(Locale.ROOT));
        b.setModulesCsv(req.modules() == null ? "" : String.join(",", req.modules().stream()
                .map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()));
        b.setActive(req.isActive() == null || req.isActive());
    }

    private static String toSlug(String raw, String fallbackName) {
        String source = raw != null && !raw.isBlank() ? raw : fallbackName;
        return source.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static BundleDto toDto(PlatformAccessBundle b) {
        List<String> mods = b.getModulesCsv() == null || b.getModulesCsv().isBlank()
                ? List.of()
                : Arrays.stream(b.getModulesCsv().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new BundleDto(b.getId(), b.getSlug(), b.getName(), b.getDescription(), b.getCategory(), mods, b.isActive());
    }
}
