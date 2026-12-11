package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.EmployeeTaxProfile;
import com.workzenhr.modules.payroll.domain.InvestmentProof;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.EmployeeTaxProfileRepository;
import com.workzenhr.modules.payroll.infrastructure.InvestmentProofRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeTaxIdentityPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Implementation of {@link TaxProfileService} — port of the tax declaration
 * service.
 *
 * <p>Rules mirrored: one profile per employee per financial year (upsert),
 * declarations move DRAFT → SUBMITTED → VERIFIED/REJECTED and only a SUBMITTED
 * declaration can be reviewed, investment proofs are SUBMITTED until reviewed and
 * are soft-deleted, and everything is tenant-scoped. The regime string is
 * stored verbatim (the calculator normalises it). Legacy stored values
 * (APPROVED declarations/proofs, PENDING proofs) are still accepted on read
 * so pre-unification rows keep working.
 *
 * <p>Deferred: proof document linkage/upload is a documents-module concern; only
 * the {@code documentId} reference is stored, never a fabricated file.
 *
 * <p>Audit H-3: on the read/delete methods the {@code employeeId} parameter
 * is the controller-authorized effective scope — non-null restricts to
 * that employee, {@code null} is the authorized workspace /
 * privileged-cleanup scope computed by TaxProfileController from
 * permissions (see {@link TaxProfileService}). Service logic is otherwise
 * unchanged; the delete ownership check below stays as defence-in-depth
 * for self-scoped (non-null) calls.
 */
@Service
@Transactional(readOnly = true)
public class TaxProfileServiceImpl implements TaxProfileService {

    private static final String DRAFT = "DRAFT";
    private static final String SUBMITTED = "SUBMITTED";
    private static final String VERIFIED = "VERIFIED";
    private static final String REJECTED = "REJECTED";
    /** Legacy status spellings (pre-unification rows); normalised on read. */
    private static final String APPROVED_LEGACY = "APPROVED";
    private static final String PENDING_LEGACY = "PENDING";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final java.util.regex.Pattern PAN_PATTERN = java.util.regex.Pattern.compile("^[A-Z]{5}\\d{4}[A-Z]$");
    private static final BigDecimal SECTION_80C_CAP = new BigDecimal("150000");
    private static final Set<String> COUNTED_RUN_STATUSES = Set.of("APPROVED", "PAID");

    private final EmployeeTaxProfileRepository profileRepository;
    private final InvestmentProofRepository proofRepository;
    private final PayrollRunRepository runRepository;
    private final PayslipRepository payslipRepository;
    private final ObjectProvider<EmployeeDirectoryPort> directoryProvider;
    private final ObjectProvider<EmployeeTaxIdentityPort> taxIdentityProvider;

    @org.springframework.beans.factory.annotation.Autowired
    public TaxProfileServiceImpl(EmployeeTaxProfileRepository profileRepository,
                                 InvestmentProofRepository proofRepository,
                                 PayrollRunRepository runRepository,
                                 PayslipRepository payslipRepository,
                                 ObjectProvider<EmployeeDirectoryPort> directoryProvider,
                                 ObjectProvider<EmployeeTaxIdentityPort> taxIdentityProvider) {
        this.profileRepository = profileRepository;
        this.proofRepository = proofRepository;
        this.runRepository = runRepository;
        this.payslipRepository = payslipRepository;
        this.directoryProvider = directoryProvider;
        this.taxIdentityProvider = taxIdentityProvider;
    }

    /** Legacy construction (tests without enrichment dependencies): list joins degrade to profile-only rows. */
    public TaxProfileServiceImpl(EmployeeTaxProfileRepository profileRepository,
                                 InvestmentProofRepository proofRepository) {
        this(profileRepository, proofRepository, null, null, null, null);
    }

    @Override
    public List<TaxProfileResponse> getTaxProfiles(String tenantId, String employeeId, String financialYear,
                                                   String scope) {
        String tenant = PayrollMapper.tenant(tenantId);
        List<EmployeeTaxProfile> profiles = employeeId != null && !employeeId.isBlank()
                ? profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(tenant, employeeId, financialYear)
                .map(List::of).orElseGet(List::of)
                : profileRepository.findByTenantIdAndFinancialYear(tenant, financialYear);
        return profiles.stream().map(PayrollMapper::taxProfile).toList();
    }

    @Override
    public TaxProfileListResponse getTaxProfileList(String tenantId, String employeeId, String financialYear,
                                                   String scope) {
        String tenant = PayrollMapper.tenant(tenantId);
        String fy = PayrollMapper.trimToNull(financialYear);
        if (fy == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        boolean mineOnly = employeeId != null && !employeeId.isBlank()
                || "mine".equalsIgnoreCase(PayrollMapper.trimToNull(scope));
        String selfId = mineOnly ? PayrollMapper.trimToNull(employeeId) : null;

        // Employee universe (identities + codes). Ports are optional at runtime;
        // when absent the tab falls back to profile-bearing employees only.
        Map<String, EmployeeTaxIdentityPort.TaxIdentity> identities = new HashMap<>();
        Map<String, String> codes = new HashMap<>();
        EmployeeDirectoryPort directory = directoryProvider == null ? null : directoryProvider.getIfAvailable();
        EmployeeTaxIdentityPort taxIdentity = taxIdentityProvider == null ? null : taxIdentityProvider.getIfAvailable();
        List<String> employeeIds = new ArrayList<>();
        if (directory != null) {
            for (EmployeeDirectoryPort.EmployeeSummary summary : directory.listSummaries(tenant)) {
                if (summary == null || summary.id() == null) {
                    continue;
                }
                employeeIds.add(summary.id());
                codes.put(summary.id(), summary.employeeCode());
            }
        }
        if (mineOnly && selfId != null && !employeeIds.contains(selfId)) {
            employeeIds = new ArrayList<>(List.of(selfId));
        }
        if (taxIdentity != null && !employeeIds.isEmpty()) {
            identities.putAll(taxIdentity.identitiesById(tenant, employeeIds));
        } else if (directory != null && !employeeIds.isEmpty()) {
            directory.summariesById(tenant, employeeIds).forEach((id, s) ->
                    identities.put(id, new EmployeeTaxIdentityPort.TaxIdentity(id, s.displayName(), null, null)));
        }

        Map<String, EmployeeTaxProfile> profilesByEmployee = new HashMap<>();
        if (mineOnly && selfId != null) {
            profileRepository.findByTenantIdAndEmployeeIdAndFinancialYear(tenant, selfId, fy)
                    .ifPresent(p -> profilesByEmployee.put(p.getEmployeeId(), p));
        } else {
            for (EmployeeTaxProfile profile : profileRepository.findByTenantIdAndFinancialYear(tenant, fy)) {
                profilesByEmployee.put(profile.getEmployeeId(), profile);
                if (!employeeIds.contains(profile.getEmployeeId())) {
                    employeeIds.add(profile.getEmployeeId());
                }
            }
        }

        Map<String, PayAgg> payByEmployee = aggregatePay(tenant, fy);
        Map<String, Integer> proofCounts = new HashMap<>();
        for (InvestmentProof proof : proofRepository.findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(tenant, fy)) {
            proofCounts.merge(proof.getEmployeeId(), 1, Integer::sum);
        }

        boolean onlySelf = mineOnly && selfId != null;
        List<TaxProfileListResponse.TaxProfileListRow> rows = new ArrayList<>();
        for (String empId : employeeIds) {
            if (onlySelf && !empId.equals(selfId)) {
                continue;
            }
            EmployeeTaxProfile profile = profilesByEmployee.get(empId);
            EmployeeTaxIdentityPort.TaxIdentity identity = identities.get(empId);
            PayAgg pay = payByEmployee.get(empId);
            rows.add(buildRow(empId, codes.getOrDefault(empId, empId),
                    identity == null ? empId : identity.fullName(),
                    identity == null ? null : identity.pan(),
                    identity == null ? null : identity.dateOfBirth(),
                    profile, pay, proofCounts.getOrDefault(empId, 0)));
        }
        rows.sort(Comparator.comparing(r -> r.employeeCode() == null ? "" : r.employeeCode()));

        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalTds = BigDecimal.ZERO;
        long withProfile = 0;
        long flagged = 0;
        for (TaxProfileListResponse.TaxProfileListRow row : rows) {
            totalGross = totalGross.add(PayrollMapper.zeroIfNull(row.grossSalary()));
            totalTds = totalTds.add(PayrollMapper.zeroIfNull(row.tdsDeducted()));
            if (row.hasProfile()) {
                withProfile++;
            }
            if (!row.flags().isEmpty()) {
                flagged++;
            }
        }
        return new TaxProfileListResponse(fy, rows,
                new TaxProfileListResponse.TaxProfileTotals(rows.size(), withProfile, totalGross, totalTds, flagged));
    }

    private static TaxProfileListResponse.TaxProfileListRow buildRow(String employeeId, String employeeCode,
            String employeeName, String pan, String dateOfBirth, EmployeeTaxProfile profile, PayAgg pay,
            int proofCount) {
        BigDecimal gross = pay == null ? BigDecimal.ZERO : pay.gross();
        BigDecimal basic = pay == null ? BigDecimal.ZERO : pay.basic();
        BigDecimal hra = pay == null ? BigDecimal.ZERO : pay.hra();
        BigDecimal allowances = pay == null ? BigDecimal.ZERO : pay.allowances();
        BigDecimal pf = pay == null ? BigDecimal.ZERO : pay.pfEmployee();
        BigDecimal pt = pay == null ? BigDecimal.ZERO : pay.professionalTax();
        BigDecimal tds = pay == null ? BigDecimal.ZERO : pay.tds();

        String regime = profile == null || profile.getRegime() == null ? "NEW" : profile.getRegime();
        BigDecimal rent = profile == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(profile.getRentPaidAnnual());
        Boolean metro = profile != null && Boolean.TRUE.equals(profile.getMetroCity());
        BigDecimal priorIncome = profile == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(profile.getPriorEmployerIncome());
        BigDecimal priorTds = profile == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(profile.getPriorEmployerTds());
        BigDecimal otherIncome = profile == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(profile.getOtherIncome());
        BigDecimal hpLoss = profile == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(profile.getHousePropertyLoss());
        Map<String, BigDecimal> declarations = parseDeclarationsLenient(profile == null ? null : profile.getDeclarations());

        List<String> flags = new ArrayList<>();
        if (pan == null || !PAN_PATTERN.matcher(pan).matches()) {
            flags.add("PAN missing or invalid");
        }
        if (profile == null) {
            flags.add("No tax profile");
        }
        if (pay == null) {
            flags.add("No payslips in the financial year");
        }
        if (priorTds.signum() > 0 && priorIncome.signum() == 0) {
            flags.add("Prior-employer TDS without income");
        }
        BigDecimal declared80C = declarations.getOrDefault("80C", BigDecimal.ZERO);
        BigDecimal deductiblePf = pf.min(SECTION_80C_CAP);
        if (declared80C.signum() > 0 && declared80C.compareTo(deductiblePf) < 0) {
            flags.add("80C declaration is below the PF contribution");
        }

        return new TaxProfileListResponse.TaxProfileListRow(employeeId, employeeCode,
                employeeName == null ? employeeId : employeeName, pan, dateOfBirth, profile != null, regime,
                gross, basic, hra, allowances, pf, pt, tds, rent, metro, priorIncome, priorTds,
                otherIncome, hpLoss, declarations, List.copyOf(flags),
                profile == null ? null : normalizeStatus(profile.getDeclarationStatus()),
                profile == null ? null : profile.getSubmittedAt(),
                profile == null ? null : profile.getSubmittedByEmail(),
                profile == null ? null : profile.getReviewedByEmail(),
                profile == null ? null : profile.getReviewedAt(),
                profile == null ? null : profile.getReviewNote(),
                proofCount);
    }

    /** FY payslip aggregates per employee from APPROVED/PAID runs (matches TdsReturnService population). */
    private Map<String, PayAgg> aggregatePay(String tenant, String financialYear) {
        Map<String, PayAgg> byEmployee = new HashMap<>();
        if (runRepository == null || payslipRepository == null) {
            return byEmployee;
        }
        int startYear = startYear(financialYear);
        for (PayrollRun run : runRepository
                .findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(tenant,
                        org.springframework.data.domain.PageRequest.of(0, 1000)).getContent()) {
            if (!COUNTED_RUN_STATUSES.contains(run.getStatus()) || run.getPeriodYear() == null
                    || run.getPeriodMonth() == null
                    || !inFinancialYear(run.getPeriodYear(), run.getPeriodMonth(), startYear)) {
                continue;
            }
            for (Payslip payslip : payslipRepository.findByTenantIdAndPayrollRunId(tenant, run.getId())) {
                if (payslip.getEmployeeId() == null) {
                    continue;
                }
                PayAgg agg = byEmployee.computeIfAbsent(payslip.getEmployeeId(), k -> new PayAgg());
                agg.add(payslip);
            }
        }
        return byEmployee;
    }

    private record PayAgg(BigDecimal[] v) {
        PayAgg() {
            this(new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
        }

        void add(Payslip p) {
            v[0] = v[0].add(PayrollMapper.zeroIfNull(p.getGross()));
            v[1] = v[1].add(PayrollMapper.zeroIfNull(p.getBasic()));
            v[2] = v[2].add(PayrollMapper.zeroIfNull(p.getHra()));
            v[3] = v[3].add(PayrollMapper.zeroIfNull(p.getAllowances()));
            v[4] = v[4].add(PayrollMapper.zeroIfNull(p.getPfEmployee()));
            v[5] = v[5].add(PayrollMapper.zeroIfNull(p.getProfessionalTax()));
            v[6] = v[6].add(PayrollMapper.zeroIfNull(p.getTds()));
        }

        BigDecimal gross() { return v[0]; }
        BigDecimal basic() { return v[1]; }
        BigDecimal hra() { return v[2]; }
        BigDecimal allowances() { return v[3]; }
        BigDecimal pfEmployee() { return v[4]; }
        BigDecimal professionalTax() { return v[5]; }
        BigDecimal tds() { return v[6]; }
    }

    private static Map<String, BigDecimal> parseDeclarationsLenient(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, BigDecimal> parsed = JSON.readValue(json, new TypeReference<Map<String, BigDecimal>>() { });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception ex) {
            // A malformed stored value must not blank the whole tax tab; the
            // compute path still fails loudly on the same data.
            return Map.of();
        }
    }

    private static int startYear(String financialYear) {
        String value = PayrollMapper.trimToNull(financialYear);
        if (value == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        try {
            return Integer.parseInt(value.substring(0, 4));
        } catch (RuntimeException ex) {
            throw PayrollMapper.invalid("Financial year must look like 2026-27.");
        }
    }

    private static boolean inFinancialYear(int year, int month, int startYear) {
        if (month >= 4) {
            return year == startYear;
        }
        return year == startYear + 1;
    }

    @Override
    @Transactional
    public TaxProfileResponse upsertTaxProfileForActor(String tenantId, String employeeId, String actorEmail,
                                                       TaxProfileUpsertRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        // Self-service (audit C-2): bind ONLY from the session employee.
        // Any client-supplied body employeeId is ignored (FE still sends it).
        String employee = PayrollMapper.trimToNull(employeeId);
        String financialYear = requireFinancialYear(request.financialYear());
        if (employee == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        EmployeeTaxProfile profile = profileRepository
                .findByTenantIdAndEmployeeIdAndFinancialYear(tenant, employee, financialYear)
                .orElseGet(() -> newProfile(tenant, employee, financialYear));
        if (request.regime() != null) {
            profile.setRegime(request.regime());
        }
        if (request.rentPaidAnnual() != null) {
            profile.setRentPaidAnnual(request.rentPaidAnnual());
        }
        if (request.metroCity() != null) {
            profile.setMetroCity(request.metroCity());
        }
        if (request.priorEmployerIncome() != null) {
            profile.setPriorEmployerIncome(request.priorEmployerIncome());
        }
        if (request.priorEmployerTds() != null) {
            profile.setPriorEmployerTds(request.priorEmployerTds());
        }
        if (request.otherIncome() != null) {
            profile.setOtherIncome(request.otherIncome());
        }
        if (request.housePropertyLoss() != null) {
            profile.setHousePropertyLoss(request.housePropertyLoss());
        }
        if (request.declarations() != null) {
            profile.setDeclarations(request.declarations());
        }
        if (request.isSeniorSelf() != null) {
            profile.setIsSeniorSelf(request.isSeniorSelf());
        }
        if (request.isVerySeniorSelf() != null) {
            profile.setIsVerySeniorSelf(request.isVerySeniorSelf());
        }
        if (request.specialRateIncomeAnnual() != null) {
            if (request.specialRateIncomeAnnual().signum() < 0) {
                throw PayrollMapper.invalid("Special-rate income cannot be negative.");
            }
            profile.setSpecialRateIncomeAnnual(request.specialRateIncomeAnnual());
        }
        profile.setUpdatedByEmail(PayrollMapper.trimToNull(actorEmail));
        return PayrollMapper.taxProfile(profileRepository.save(profile));
    }

    @Override
    @Transactional
    public TaxProfileResponse submitDeclaration(String tenantId, String employeeId, String actorEmail,
                                                DeclarationSubmitRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        // Self-service (audit C-2): bind ONLY from the session employee.
        // Any client-supplied body employeeId is ignored (FE still sends it).
        String employee = PayrollMapper.trimToNull(employeeId);
        String financialYear = requireFinancialYear(request.financialYear());
        if (employee == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        EmployeeTaxProfile profile = profileRepository
                .findByTenantIdAndEmployeeIdAndFinancialYear(tenant, employee, financialYear)
                .orElseThrow(() -> PayrollMapper.notFound("Tax profile"));
        if (VERIFIED.equals(profile.getDeclarationStatus()) || APPROVED_LEGACY.equals(profile.getDeclarationStatus())) {
            throw PayrollMapper.conflict("This declaration is already verified.");
        }
        profile.setDeclarationStatus(SUBMITTED);
        profile.setSubmittedAt(LocalDateTime.now());
        profile.setSubmittedByEmail(PayrollMapper.trimToNull(actorEmail));
        return PayrollMapper.taxProfile(profileRepository.save(profile));
    }

    @Override
    @Transactional
    public TaxProfileResponse reviewDeclaration(String tenantId, String actorEmail,
                                                DeclarationReviewRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(request.employeeId());
        if (employee == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        EmployeeTaxProfile profile = profileRepository
                .findByTenantIdAndEmployeeIdAndFinancialYear(tenant, employee,
                        requireFinancialYear(request.financialYear()))
                .orElseThrow(() -> PayrollMapper.notFound("Tax profile"));
        if (!SUBMITTED.equals(profile.getDeclarationStatus())) {
            throw PayrollMapper.conflict("Only a submitted declaration can be reviewed.");
        }
        profile.setDeclarationStatus(decisionStatus(request.decision()));
        profile.setReviewedByEmail(PayrollMapper.trimToNull(actorEmail));
        profile.setReviewedAt(LocalDateTime.now());
        profile.setReviewNote(PayrollMapper.trimToNull(request.note()));
        return PayrollMapper.taxProfile(profileRepository.save(profile));
    }

    @Override
    public List<InvestmentProofResponse> listInvestmentProofsForActor(String tenantId, String employeeId,
                                                                      String financialYear) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(employeeId);
        List<InvestmentProof> proofs = employee == null
                ? proofRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant)
                : proofRepository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(
                tenant, employee, financialYear);
        return proofs.stream().map(PayrollMapper::proof).toList();
    }

    @Override
    public List<InvestmentProofResponse> listInvestmentProofsForActorScoped(String tenantId, String employeeId,
                                                                            String financialYear) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(employeeId);
        String fy = PayrollMapper.trimToNull(financialYear);
        List<InvestmentProof> proofs;
        if (employee != null && fy != null) {
            proofs = proofRepository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(
                    tenant, employee, fy);
        } else if (employee != null) {
            proofs = proofRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant, employee);
        } else if (fy != null) {
            proofs = proofRepository.findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(tenant, fy);
        } else {
            proofs = proofRepository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant);
        }
        return proofs.stream().map(PayrollMapper::proof).toList();
    }

    @Override
    @Transactional
    public InvestmentProofResponse createInvestmentProofForActor(String tenantId, String employeeId,
                                                                 String actorEmail,
                                                                 InvestmentProofCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        // Self-service (audit C-2): bind ONLY from the session employee.
        // Any client-supplied body employeeId is ignored (FE still sends it).
        String employee = PayrollMapper.trimToNull(employeeId);
        String financialYear = requireFinancialYear(request.financialYear());
        if (employee == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        if (request.amount() != null && request.amount().signum() < 0) {
            throw PayrollMapper.invalid("Amount cannot be negative.");
        }
        String profileId = profileRepository
                .findByTenantIdAndEmployeeIdAndFinancialYear(tenant, employee, financialYear)
                .map(EmployeeTaxProfile::getId)
                .orElse(null);

        InvestmentProof proof = new InvestmentProof();
        proof.setTenantId(tenant);
        proof.setEmployeeId(employee);
        proof.setTaxProfileId(profileId);
        proof.setFinancialYear(financialYear);
        proof.setSection(PayrollMapper.trimToNull(request.section()));
        proof.setLabel(PayrollMapper.trimToNull(request.label()));
        proof.setAmount(request.amount());
        proof.setDocumentId(PayrollMapper.trimToNull(request.documentId()));
        proof.setStatus(SUBMITTED);
        proof.setCreatedByEmail(PayrollMapper.trimToNull(actorEmail));
        return PayrollMapper.proof(proofRepository.save(proof));
    }

    @Override
    @Transactional
    public InvestmentProofResponse reviewInvestmentProofForActor(String tenantId, String actorEmail,
                                                                 InvestmentProofReviewRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        InvestmentProof proof = proofRepository
                .findByTenantIdAndIdAndDeletedAtIsNull(tenant, request.proofId())
                .orElseThrow(() -> PayrollMapper.notFound("Investment proof"));
        if (!SUBMITTED.equals(proof.getStatus()) && !PENDING_LEGACY.equals(proof.getStatus())) {
            throw PayrollMapper.conflict("This proof has already been reviewed.");
        }
        proof.setStatus(decisionStatus(request.decision()));
        proof.setReviewedByEmail(PayrollMapper.trimToNull(actorEmail));
        proof.setReviewedAt(LocalDateTime.now());
        proof.setReviewNote(PayrollMapper.trimToNull(request.note()));
        return PayrollMapper.proof(proofRepository.save(proof));
    }

    @Override
    @Transactional
    public InvestmentProofResponse deleteInvestmentProofForActor(String tenantId, String employeeId,
                                                                 String proofId) {
        String tenant = PayrollMapper.tenant(tenantId);
        InvestmentProof proof = proofRepository.findByTenantIdAndIdAndDeletedAtIsNull(tenant, proofId)
                .orElseThrow(() -> PayrollMapper.notFound("Investment proof"));
        if (employeeId != null && !employeeId.isBlank() && !employeeId.equals(proof.getEmployeeId())) {
            throw PayrollMapper.notFound("Investment proof");
        }
        proof.setDeletedAt(LocalDateTime.now());
        return PayrollMapper.proof(proofRepository.save(proof));
    }

    private static EmployeeTaxProfile newProfile(String tenantId, String employeeId, String financialYear) {
        EmployeeTaxProfile profile = new EmployeeTaxProfile();
        profile.setTenantId(tenantId);
        profile.setEmployeeId(employeeId);
        profile.setFinancialYear(financialYear);
        profile.setRegime("NEW");
        profile.setDeclarationStatus(DRAFT);
        return profile;
    }

    private static String decisionStatus(String decision) {
        String value = PayrollMapper.trimToNull(decision);
        if (value == null) {
            throw PayrollMapper.invalid("Decision is required.");
        }
        if ("APPROVE".equalsIgnoreCase(value) || VERIFIED.equalsIgnoreCase(value)
                || APPROVED_LEGACY.equalsIgnoreCase(value)) {
            return VERIFIED;
        }
        if ("REJECT".equalsIgnoreCase(value) || REJECTED.equalsIgnoreCase(value)) {
            return REJECTED;
        }
        throw PayrollMapper.invalid("Decision must be APPROVE or REJECT.");
    }

    /** Bridges legacy stored statuses (APPROVED/PENDING) to the unified vocabulary on read. */
    static String normalizeStatus(String status) {
        if (status == null) {
            return null;
        }
        if (APPROVED_LEGACY.equals(status)) {
            return VERIFIED;
        }
        if (PENDING_LEGACY.equals(status)) {
            return SUBMITTED;
        }
        return status;
    }

    private static String requireFinancialYear(String financialYear) {
        String value = PayrollMapper.trimToNull(financialYear);
        if (value == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        return value;
    }
}
