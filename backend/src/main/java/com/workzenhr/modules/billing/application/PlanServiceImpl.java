package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plan catalog operations — port of TS {@code services/plan.service.server.ts}.
 * Platform-level (no tenantId): plans are the platform catalog, not tenant
 * data.
 *
 * <p>Deferred (documented, never faked): TS platform audit writes
 * ({@code plan.created}/{@code plan.updated}) need the platform-admin audit
 * contract, which billing cannot import — audits are skipped here until
 * that foundation port lands. The plan version is bumped ONLY on an
 * effective pricing/modules change via an atomic SQL increment
 * ({@code PlanRepository#incrementVersion}), mirroring TS.
 */
@Service
@Transactional(readOnly = true)
public class PlanServiceImpl implements PlanService {

    private final PlanRepository planRepository;
    private final PlanConfigService planConfigService;
    private final ModuleCatalogService moduleCatalogService;
    private final Clock clock;

    @Autowired
    public PlanServiceImpl(PlanRepository planRepository,
                           PlanConfigService planConfigService,
                           ModuleCatalogService moduleCatalogService) {
        this(planRepository, planConfigService, moduleCatalogService, Clock.systemUTC());
    }

    PlanServiceImpl(PlanRepository planRepository,
                    PlanConfigService planConfigService,
                    ModuleCatalogService moduleCatalogService,
                    Clock clock) {
        this.planRepository = planRepository;
        this.planConfigService = planConfigService;
        this.moduleCatalogService = moduleCatalogService;
        this.clock = clock;
    }

    @Override
    public PlanListResponseDTO listPlans() {
        List<PlanDTO> rows = planRepository.findAllByOrderBySortOrderAscKeyAsc().stream()
                .map(PlanServiceImpl::toDTO)
                .toList();
        return new PlanListResponseDTO(rows, rows.size(), 1, rows.size());
    }

    @Override
    public PublicPlanListResponseDTO listPublicPlans() {
        List<PlanDTO> rows = planRepository.findAllByIsActiveTrueOrderBySortOrderAsc().stream()
                .map(PlanServiceImpl::toDTO)
                .toList();
        return new PublicPlanListResponseDTO(rows);
    }

    @Override
    @Transactional
    public PlanDTO createPlan(PlanCreateRequest request) {
        if (request == null || request.key() == null || request.key().isBlank()) {
            throw new BusinessException("VALIDATION_FAILED", 400, "Plan key is required.");
        }
        String key = request.key().trim().toLowerCase(Locale.ROOT);
        if (planRepository.existsByKey(key)) {
            throw new BusinessException(
                    "PLAN_KEY_TAKEN", 409, "A plan with key \"" + key + "\" already exists.");
        }
        PlanConfigDTO config = planConfigService.mergePlanConfig(null, overridesFromCreate(request));
        LegacyPlanFieldsDTO legacy = planConfigService.legacyPlanFields(config);
        String modules = planConfigService.effectiveModules(request.modules())
                .orElseGet(() -> BillingJson.stringArrayToJson(moduleCatalogService.alwaysOnModules()));

        Instant now = Instant.now(clock);
        Plan plan = new Plan();
        plan.setKey(key);
        plan.setName(request.name() != null ? request.name().trim() : "");
        plan.setDescription(request.description() != null ? request.description().trim() : "");
        // Legacy and canonical values are written together, never separately.
        plan.setPriceMonthly(legacy.priceMonthly());
        plan.setPriceYearly(legacy.priceYearly());
        plan.setMaxEmployees(legacy.maxEmployees());
        plan.setPricingModel(config.pricingModel());
        plan.setPerSeatMonthlyPaise(config.perSeatMonthlyPaise());
        plan.setPerSeatYearlyPaise(config.perSeatYearlyPaise());
        plan.setIncludedSeats(config.includedSeats());
        plan.setMaxSeats(config.maxSeats());
        plan.setAnnualPolicy(config.annualPolicy());
        plan.setTiersJson(BillingJson.tiersToJson(config.tiers()));
        plan.setVersion(1);
        plan.setModules(modules);
        plan.setFeatures(BillingJson.stringArrayToJson(
                request.features() != null ? request.features() : List.of()));
        plan.setActive(true);
        plan.setPopular(Boolean.TRUE.equals(request.isPopular()));
        plan.setSortOrder(request.sortOrder() != null ? request.sortOrder() : 0);
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);

        Plan saved;
        try {
            saved = planRepository.save(plan);
        } catch (DataIntegrityViolationException e) {
            // Concurrent create won the unique-key race (TS: same 409).
            throw new BusinessException(
                    "PLAN_KEY_TAKEN", 409, "A plan with key \"" + key + "\" already exists.");
        }
        return toDTO(saved);
    }

    @Override
    @Transactional
    public PlanDTO patchPlan(String id, PlanPatchRequest request) {
        Plan plan = planRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Plan not found."));
        if (request == null) {
            // 17 components, all null = no effective change (TS empty patch).
            request = new PlanPatchRequest(
                    null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null);
        }

        PlanConfigDTO previous = planConfigService.planConfigOf(plan);
        boolean pricingTouched = request.pricingModel() != null
                || request.perSeatMonthlyPaise() != null
                || request.perSeatYearlyPaise() != null
                || request.includedSeats() != null
                || request.maxSeats() != null
                || request.annualPolicy() != null
                || request.tiers() != null
                || request.priceMonthly() != null
                || request.priceYearly() != null
                || request.maxEmployees() != null;
        PlanConfigDTO config = pricingTouched
                ? planConfigService.mergePlanConfig(previous, overridesFromPatch(request))
                : previous;
        LegacyPlanFieldsDTO legacy = planConfigService.legacyPlanFields(config);
        // Omitted modules preserve the stored value (including NULL).
        Optional<String> modulesToPersist = planConfigService.effectiveModules(request.modules());

        // Version identifies snapshot terms: bump ONLY on an effective
        // pricing/modules change — field presence alone never bumps.
        boolean pricingChanged = pricingTouched && !planConfigService.planPricingEqual(previous, config);
        boolean modulesChanged = modulesToPersist.isPresent()
                && !modulesToPersist.get().equals(plan.getModules());

        if (request.name() != null) {
            plan.setName(request.name().trim());
        }
        if (request.description() != null) {
            plan.setDescription(request.description().trim());
        }
        if (request.features() != null) {
            plan.setFeatures(BillingJson.stringArrayToJson(request.features()));
        }
        if (request.isActive() != null) {
            plan.setActive(request.isActive());
        }
        if (request.isPopular() != null) {
            plan.setPopular(request.isPopular());
        }
        if (request.sortOrder() != null) {
            plan.setSortOrder(request.sortOrder());
        }
        if (pricingChanged) {
            plan.setPriceMonthly(legacy.priceMonthly());
            plan.setPriceYearly(legacy.priceYearly());
            plan.setMaxEmployees(legacy.maxEmployees());
            plan.setPricingModel(config.pricingModel());
            plan.setPerSeatMonthlyPaise(config.perSeatMonthlyPaise());
            plan.setPerSeatYearlyPaise(config.perSeatYearlyPaise());
            plan.setIncludedSeats(config.includedSeats());
            plan.setMaxSeats(config.maxSeats());
            plan.setAnnualPolicy(config.annualPolicy());
            plan.setTiersJson(BillingJson.tiersToJson(config.tiers()));
        }
        if (modulesChanged) {
            plan.setModules(modulesToPersist.get());
        }
        plan.setUpdatedAt(Instant.now(clock));

        Plan saved = planRepository.save(plan);
        if (pricingChanged || modulesChanged) {
            int rows = planRepository.incrementVersion(id);
            if (rows == 0) {
                throw new BusinessException("NOT_FOUND", 404, "Plan not found.");
            }
            saved.setVersion(saved.getVersion() + 1);
        }
        return toDTO(saved);
    }

    /**
     * Plan row -&gt; DTO (TS {@code planToDTO}). {@code modules} is null when
     * the stored column is NULL (uninitialized, per the skeleton DTO
     * contract); malformed stored JSON degrades to an empty list.
     */
    static PlanDTO toDTO(Plan plan) {
        List<String> modules = plan.getModules() == null
                ? null
                : BillingJson.parseStringArraySafe(plan.getModules());
        return new PlanDTO(
                plan.getId(),
                plan.getKey(),
                plan.getName(),
                plan.getDescription(),
                plan.getPriceMonthly(),
                plan.getPriceYearly(),
                plan.getMaxEmployees(),
                BillingJson.parseStringArraySafe(plan.getFeatures()),
                plan.isActive(),
                plan.isPopular(),
                plan.getSortOrder(),
                plan.getPricingModel(),
                plan.getPerSeatMonthlyPaise(),
                plan.getPerSeatYearlyPaise(),
                plan.getIncludedSeats(),
                plan.getMaxSeats(),
                plan.getAnnualPolicy(),
                BillingJson.parseTiersSafe(plan.getTiersJson()),
                modules,
                plan.getModules() != null,
                plan.getVersion());
    }

    private static PlanConfigOverridesDTO overridesFromCreate(PlanCreateRequest request) {
        return new PlanConfigOverridesDTO(
                request.pricingModel(),
                request.perSeatMonthlyPaise(),
                request.perSeatYearlyPaise(),
                request.includedSeats(),
                request.maxSeats(),
                request.annualPolicy(),
                request.tiers(),
                request.priceMonthly(),
                request.priceYearly(),
                request.maxEmployees());
    }

    private static PlanConfigOverridesDTO overridesFromPatch(PlanPatchRequest request) {
        return new PlanConfigOverridesDTO(
                request.pricingModel(),
                request.perSeatMonthlyPaise(),
                request.perSeatYearlyPaise(),
                request.includedSeats(),
                request.maxSeats(),
                request.annualPolicy(),
                request.tiers(),
                request.priceMonthly(),
                request.priceYearly(),
                request.maxEmployees());
    }
}
