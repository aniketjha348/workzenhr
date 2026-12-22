package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.platformadmin.domain.PlatformGlobalHoliday;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformGlobalHolidayRepository;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Platform global holiday repository (SUPPORT+ read, OPERATIONS+ write). */
@RestController
@RequestMapping("/api/v1/platform/global-holidays")
public class PlatformGlobalHolidayController {

    private final PlatformGlobalHolidayRepository repo;

    public PlatformGlobalHolidayController(PlatformGlobalHolidayRepository repo) {
        this.repo = repo;
    }

    public record HolidayDto(String id, String holidayKey, String name, String date, int year,
                             String countryCode, String type, String description) {
    }

    public record HolidayRequest(@NotBlank String name, @NotBlank String date, String countryCode,
                                 String type, String description, String holidayKey) {
    }

    @GetMapping
    public ApiResponse<List<HolidayDto>> list(@RequestParam(required = false) Integer year) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        List<PlatformGlobalHoliday> rows = year != null
                ? repo.findByHolidayYearOrderByHolidayDateAsc(year)
                : repo.findAllByOrderByHolidayDateAsc();
        return ApiResponse.ok(rows.stream().map(PlatformGlobalHolidayController::toDto).toList());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<HolidayDto>> create(@Valid @RequestBody HolidayRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformGlobalHoliday h = new PlatformGlobalHoliday();
        Instant now = Instant.now();
        applyFields(h, req);
        h.setCreatedAt(now);
        h.setUpdatedAt(now);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(toDto(repo.save(h))));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<HolidayDto> update(@PathVariable String id, @Valid @RequestBody HolidayRequest req) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformGlobalHoliday h = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Global holiday not found.", 404, "NOT_FOUND"));
        applyFields(h, req);
        h.setUpdatedAt(Instant.now());
        return ApiResponse.ok(toDto(repo.save(h)));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS);
        PlatformGlobalHoliday h = repo.findById(id)
                .orElseThrow(() -> new BusinessException("Global holiday not found.", 404, "NOT_FOUND"));
        repo.delete(h);
        return ApiResponse.ok(Boolean.TRUE);
    }

    private static void applyFields(PlatformGlobalHoliday h, HolidayRequest req) {
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(req.date().trim());
        } catch (Exception e) {
            throw new BusinessException("Date must be a valid YYYY-MM-DD value.");
        }
        String name = req.name().trim();
        String key = req.holidayKey() != null && !req.holidayKey().isBlank()
                ? req.holidayKey().trim().toLowerCase(Locale.ROOT)
                : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        h.setName(name);
        h.setHolidayKey(key.isBlank() ? "holiday-" + parsed : key);
        h.setHolidayDate(parsed.toString());
        h.setHolidayYear(parsed.getYear());
        h.setCountryCode(req.countryCode() == null || req.countryCode().isBlank()
                ? "IN" : req.countryCode().trim().toUpperCase(Locale.ROOT));
        h.setType(req.type() == null || req.type().isBlank()
                ? "NATIONAL" : req.type().trim().toUpperCase(Locale.ROOT));
        h.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().trim());
    }

    private static HolidayDto toDto(PlatformGlobalHoliday h) {
        return new HolidayDto(h.getId(), h.getHolidayKey(), h.getName(), h.getHolidayDate(),
                h.getHolidayYear(), h.getCountryCode(), h.getType(), h.getDescription());
    }
}
