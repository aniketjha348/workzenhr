package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.payroll.calculators.ContractorPayComputation;
import com.workzenhr.modules.payroll.calculators.ContractorPayInput;
import com.workzenhr.modules.payroll.calculators.ContractorTdsCalculator;
import com.workzenhr.modules.payroll.calculators.ContractorTdsSection;
import com.workzenhr.modules.payroll.calculators.PayrollEngineConfig;
import com.workzenhr.modules.payroll.calculators.PayrollRuleConfig;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.domain.PayrollContractorSession;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorSessionRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.platform.tenant.ContractorSourcePort;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contractor master + run payslip generation (Wave R4 foundation; Zoho Y14
 * parity: profiles, auto-TDS §393/194J, optional EPF/ESI, unified runs).
 * Follows the SalaryComponent service pattern: tenant-scoped queries,
 * PayrollMapper error helpers, soft state via {@code status} (no delete —
 * ENDED is the terminal contractor state). Permission gates are in
 * {@code ContractorController}.
 *
 * <p>Wave U3/V32 adds portal sessions (exchange/view/logout, fixed 12h
 * expiry, generic-403 enforcement, mint rotation revoking sessions) and
 * the from-employee create ({@code ContractorSourcePort} copy + CON-&lt;n&gt;
 * auto-code + one-live-contractor-per-source-employee 409 guard).</p>
 *
 * <p>Wave W3/V35 adds portal PASSWORD login as a second, independent
 * credential for the same V32 sessions: HR sets a BCrypt-hashed password
 * (foundation auth {@code PasswordHasher} — {@code payroll} may depend on
 * {@code modules.auth} like {@code platform}/{@code common}, see
 * {@code ModularArchitectureTest}; the employees module's login-strength
 * helper is package-private and cross-module use is forbidden anyway, so
 * the v1 ≥8 + letter + digit rule is duplicated locally, documented),
 * and the public exchange resolves (host-resolved tenant, contractor
 * code) → password check → the identical session row the token exchange
 * creates. Token rotation never clears the password; every password
 * failure answers the session generic 403.</p>
 *
 * <p><b>COMPUTERUN INTEGRATION — exact hook for the integrator (NOT wired in
 * this slice; the assembler/run facade is owned by a parallel agent):</b></p>
 * <pre>
 * // PayrollRunServiceImpl.computeRun(...) — inside the employee loop's
 * // transaction, AFTER the employee loop finishes and BEFORE
 * // PayrollEngine.summarizePayslips(computations) sets the run totals:
 *
 * ContractorGenerationSummaryResponse contractors =
 *         contractorService.generatePayslipsForRun(tenant, run.getProcessedBy(), run.getId());
 *
 * var summary = PayrollEngine.summarizePayslips(computations);
 * run.setTotalGross(summary.totalGross().add(contractors.totalGross()));
 * run.setTotalDeductions(summary.totalDeductions().add(contractors.totalDeductions()));
 * run.setTotalTds(summary.totalTds().add(contractors.totalTds()));
 * run.setTotalNet(summary.totalNet().add(contractors.totalNet()));
 * run.setEmployerCost(summary.employerCost().add(contractors.totalEmployerCost()));
 * // employeeCount stays EMPLOYEE-only (contractor count is NOT merged into
 * // it — see below); workingDays/computeStatus handling unchanged.
 * </pre>
 * <ul>
 *   <li><b>Recalculate:</b> before {@code computeRun} re-runs, the recalculate
 *       path must {@code deleteByTenantIdAndPayrollRunId(tenant, runId)} on
 *       the contractor-payslip repository (same precedent as clearing the
 *       run's employee payslips / arrears lines), otherwise the per-run
 *       idempotency skip (Wave S2) would keep STALE contractor amounts computed
 *       under the old profile/rates. Reverse must likewise delete the run's
 *       contractor payslips (a REVERSED run must not leave payable rows).</li>
 *   <li><b>Unified summary shape:</b> run totals (gross/deductions/TDS/net/
 *       employer cost) become employee+contractor sums — that is the Zoho
 *       "unified run" meaning. {@code employeeCount} deliberately remains
 *       the employee count; the contractor count for the run is
 *       {@code payslipRepository.countByTenantIdAndPayrollRunId(...)} (or the
 *       generation summary's generated+skipped). If a future UI needs both
 *       counts on {@code PayrollRunResponse}, that is an integrator schema
 *       decision (a new column + response field), not merged silently here.</li>
 *   <li><b>Disbursement/export warning (load-bearing):</b> markPaid, bank
 *       advice and CSV/statutory exports currently aggregate EMPLOYEE
 *       payslips only. Once the hook above lands, those paths MUST union
 *       contractor payslips (or read the merged run totals) — otherwise
 *       contractor net is included in run totals but never paid/exported.
 *       That wiring belongs to the same integrator change as the hook.</li>
 *   <li><b>Config:</b> this standalone generation normalizes the vendor
 *       preset config for the run period start (period-aware PF ceiling).
 *       When the hook lands inside computeRun, the integrator may instead
 *       pass the run's already-resolved tenant pack config — that needs a
 *       config-accepting overload on this service; the preset path stays
 *       correct when no pack is published (Zoho preset model).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class ContractorServiceImpl implements ContractorService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_ENDED = "ENDED";
    private static final Set<String> STATUSES = Set.of(STATUS_ACTIVE, STATUS_ENDED);
    /**
     * Run states a standalone generation must never attach payslips to.
     * Deliberately status-based, NOT run-type based: generation is run-type
     * agnostic (Wave S2), so a FINAL_SETTLEMENT (or OFF_CYCLE/BONUS) run still
     * in DRAFT generates fine, while any run type in PAID/LOCKED/REVERSED/
     * CANCELLED is refused.
     */
    private static final Set<String> GENERATION_REFUSED_RUN_STATUSES =
            Set.of("PAID", "LOCKED", "REVERSED", "CANCELLED");

    /** Generic 403 for every portal-token failure mode (missing/wrong/burned/expired) — identical so no oracle leaks which fired. */
    private static final String PORTAL_TOKEN_FORBIDDEN_MESSAGE =
            "Contractor portal token is missing or invalid.";
    /** Generic 403 for every portal-session failure mode (missing/unknown/expired/revoked). */
    private static final String SESSION_FORBIDDEN_MESSAGE =
            "Contractor portal session is missing or invalid.";
    /**
     * Generic 403 for every portal-password-login failure mode
     * (unresolved/inactive host tenant, unknown code, unset password,
     * wrong password): deliberately the SAME message as the session
     * failures — a password login mints a session, and no oracle may
     * reveal which check fired, within or across the two exchanges.
     */
    private static final String PASSWORD_LOGIN_FORBIDDEN_MESSAGE = SESSION_FORBIDDEN_MESSAGE;
    /** Auto-sequence shape for from-employee contractor codes (mirrors the EMP-&lt;n&gt; employee pattern). */
    private static final Pattern CONTRACTOR_CODE_RE = Pattern.compile("^CON-(\\d+)$");

    private final PayrollContractorRepository contractorRepository;
    private final PayrollContractorPayslipRepository payslipRepository;
    private final PayrollRunRepository runRepository;
    /** Portal sessions (V32/U3); null only on the legacy test constructor — session methods then refuse 501 and mint skips revocation. */
    private final PayrollContractorSessionRepository sessionRepository;
    /** From-employee facts source (V32/U3 foundation port); null only on the legacy test constructor — from-employee then refuses 501. */
    private final ContractorSourcePort contractorSourcePort;
    /** Portal password hashing (V35, foundation auth port); null only on the legacy test constructor — password paths then refuse 501. */
    private final PasswordHasher passwordHasher;
    /**
     * Mid-transaction RLS binder (foundation auth component): public portal
     * requests start in platform scope and bind the resolved contractor's
     * tenant before touching payslips/sessions. Null in plain unit tests.
     */
    private final TenantRlsBinder rlsBinder;

    @Autowired
    public ContractorServiceImpl(PayrollContractorRepository contractorRepository,
                                  PayrollContractorPayslipRepository payslipRepository,
                                  PayrollRunRepository runRepository,
                                  PayrollContractorSessionRepository sessionRepository,
                                  ContractorSourcePort contractorSourcePort,
                                  PasswordHasher passwordHasher,
                                  ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this.contractorRepository = contractorRepository;
        this.payslipRepository = payslipRepository;
        this.runRepository = runRepository;
        this.sessionRepository = sessionRepository;
        this.contractorSourcePort = contractorSourcePort;
        this.passwordHasher = passwordHasher;
        this.rlsBinder = rlsBinderProvider == null ? null : rlsBinderProvider.getIfAvailable();
    }

    /** Legacy 5-arg construction (pre-V35 tests): portal password paths are unwired. */
    public ContractorServiceImpl(PayrollContractorRepository contractorRepository,
                                  PayrollContractorPayslipRepository payslipRepository,
                                  PayrollRunRepository runRepository,
                                  PayrollContractorSessionRepository sessionRepository,
                                  ContractorSourcePort contractorSourcePort) {
        this(contractorRepository, payslipRepository, runRepository, sessionRepository,
                contractorSourcePort, null, null);
    }

    /** Legacy constructor (pre-U3 wiring/tests): session + from-employee + password paths are unwired. */
    public ContractorServiceImpl(PayrollContractorRepository contractorRepository,
                                  PayrollContractorPayslipRepository payslipRepository,
                                  PayrollRunRepository runRepository) {
        this(contractorRepository, payslipRepository, runRepository, null, null, null, null);
    }

    @Override
    public List<ContractorResponse> listContractorsForActor(String tenantId, String status) {
        String tenant = PayrollMapper.tenant(tenantId);
        String normalized = PayrollMapper.trimToNull(status);
        if (normalized == null) {
            normalized = STATUS_ACTIVE;
        } else {
            normalized = normalized.toUpperCase(Locale.ROOT);
            if (!STATUSES.contains(normalized)) {
                throw ContractorMapper.invalid("Contractor status must be ACTIVE or ENDED.");
            }
        }
        return contractorRepository
                .findByTenantIdAndStatusOrderByContractorCodeAsc(tenant, normalized)
                .stream().map(ContractorMapper::contractor).toList();
    }

    @Override
    public ContractorResponse getContractorForActor(String tenantId, String contractorId) {
        return ContractorMapper.contractor(find(tenantId, contractorId));
    }

    @Override
    @Transactional
    public ContractorResponse createContractorForActor(String tenantId, String actorEmail,
                                                       ContractorCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        if (request == null) {
            throw ContractorMapper.invalid("Contractor payload is required.");
        }
        String code = PayrollMapper.trimToNull(request.contractorCode());
        if (code == null) {
            throw ContractorMapper.invalid("Contractor code is required.");
        }
        String name = PayrollMapper.trimToNull(request.name());
        if (name == null) {
            throw ContractorMapper.invalid("Contractor name is required.");
        }
        BigDecimal payRate = request.payRateMonthly();
        if (payRate == null || payRate.signum() < 0) {
            throw ContractorMapper.invalid("Pay rate monthly must be zero or greater.");
        }
        ContractorTdsSection section = parseSection(request.tdsSection());
        validateContractWindow(request.contractStart(), request.contractEnd());
        if (contractorRepository.existsByTenantIdAndContractorCode(tenant, code)) {
            throw ContractorMapper.conflict("A contractor with this code already exists.");
        }

        PayrollContractor contractor = new PayrollContractor();
        contractor.setTenantId(tenant);
        contractor.setContractorCode(code);
        contractor.setName(name);
        contractor.setEmail(PayrollMapper.trimToNull(request.email()));
        contractor.setPhone(PayrollMapper.trimToNull(request.phone()));
        contractor.setPan(PayrollMapper.trimToNull(request.pan()));
        String accountNumber = PayrollMapper.trimToNull(request.bankAccountNumber());
        contractor.setBankAccountNumber(accountNumber);
        contractor.setBankAccountLast4(ContractorMapper.bankAccountLast4(accountNumber));
        contractor.setBankIfsc(PayrollMapper.trimToNull(request.bankIfsc()));
        contractor.setBankName(PayrollMapper.trimToNull(request.bankName()));
        contractor.setPayRateMonthly(payRate);
        String method = ContractorMapper.paymentMethod(request.paymentMethod(), false);
        contractor.setPaymentMethod(method == null ? ContractorMapper.DEFAULT_PAYMENT_METHOD : method);
        contractor.setTdsSection(section.name());
        contractor.setTdsRateOverride(ContractorMapper.tdsRateOverride(request.tdsRateOverride()));
        contractor.setEpfEnabled(Boolean.TRUE.equals(request.epfEnabled()));
        contractor.setEsiEnabled(Boolean.TRUE.equals(request.esiEnabled()));
        contractor.setUan(PayrollMapper.trimToNull(request.uan()));
        contractor.setEsiNumber(PayrollMapper.trimToNull(request.esiNumber()));
        contractor.setDepartmentId(PayrollMapper.trimToNull(request.departmentId()));
        contractor.setDesignationId(PayrollMapper.trimToNull(request.designationId()));
        contractor.setManagerEmployeeId(PayrollMapper.trimToNull(request.managerEmployeeId()));
        contractor.setContractStart(request.contractStart());
        contractor.setContractEnd(request.contractEnd());
        contractor.setStatus(STATUS_ACTIVE);
        contractor.setPortalEmail(PayrollMapper.trimToNull(request.portalEmail()));
        LocalDateTime now = LocalDateTime.now();
        contractor.setCreatedAt(now);
        contractor.setUpdatedAt(now);
        return ContractorMapper.contractor(contractorRepository.save(contractor));
    }

    @Override
    @Transactional
    public ContractorResponse updateContractorForActor(String tenantId, String actorEmail,
                                                       String contractorId,
                                                       ContractorPatchRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        if (request == null) {
            throw ContractorMapper.invalid("Contractor payload is required.");
        }
        PayrollContractor contractor = find(tenant, contractorId);
        if (request.contractorCode() != null) {
            String code = PayrollMapper.trimToNull(request.contractorCode());
            if (code == null) {
                throw ContractorMapper.invalid("Contractor code cannot be blank.");
            }
            if (!code.equals(contractor.getContractorCode())
                    && contractorRepository.existsByTenantIdAndContractorCode(tenant, code)) {
                throw ContractorMapper.conflict("A contractor with this code already exists.");
            }
            contractor.setContractorCode(code);
        }
        if (request.name() != null) {
            String name = PayrollMapper.trimToNull(request.name());
            if (name == null) {
                throw ContractorMapper.invalid("Contractor name cannot be blank.");
            }
            contractor.setName(name);
        }
        if (request.email() != null) {
            contractor.setEmail(PayrollMapper.trimToNull(request.email()));
        }
        if (request.phone() != null) {
            contractor.setPhone(PayrollMapper.trimToNull(request.phone()));
        }
        if (request.pan() != null) {
            contractor.setPan(PayrollMapper.trimToNull(request.pan()));
        }
        if (request.bankAccountNumber() != null) {
            String accountNumber = PayrollMapper.trimToNull(request.bankAccountNumber());
            contractor.setBankAccountNumber(accountNumber);
            contractor.setBankAccountLast4(ContractorMapper.bankAccountLast4(accountNumber));
        }
        if (request.bankIfsc() != null) {
            contractor.setBankIfsc(PayrollMapper.trimToNull(request.bankIfsc()));
        }
        if (request.bankName() != null) {
            contractor.setBankName(PayrollMapper.trimToNull(request.bankName()));
        }
        if (request.payRateMonthly() != null) {
            if (request.payRateMonthly().signum() < 0) {
                throw ContractorMapper.invalid("Pay rate monthly must be zero or greater.");
            }
            contractor.setPayRateMonthly(request.payRateMonthly());
        }
        if (request.paymentMethod() != null) {
            contractor.setPaymentMethod(ContractorMapper.paymentMethod(request.paymentMethod(), true));
        }
        if (request.tdsSection() != null) {
            contractor.setTdsSection(parseSection(request.tdsSection()).name());
        }
        if (request.tdsRateOverride() != null) {
            contractor.setTdsRateOverride(ContractorMapper.tdsRateOverride(request.tdsRateOverride()));
        }
        if (request.epfEnabled() != null) {
            contractor.setEpfEnabled(request.epfEnabled());
        }
        if (request.esiEnabled() != null) {
            contractor.setEsiEnabled(request.esiEnabled());
        }
        if (request.uan() != null) {
            contractor.setUan(PayrollMapper.trimToNull(request.uan()));
        }
        if (request.esiNumber() != null) {
            contractor.setEsiNumber(PayrollMapper.trimToNull(request.esiNumber()));
        }
        if (request.departmentId() != null) {
            contractor.setDepartmentId(PayrollMapper.trimToNull(request.departmentId()));
        }
        if (request.designationId() != null) {
            contractor.setDesignationId(PayrollMapper.trimToNull(request.designationId()));
        }
        if (request.managerEmployeeId() != null) {
            contractor.setManagerEmployeeId(PayrollMapper.trimToNull(request.managerEmployeeId()));
        }
        if (request.contractStart() != null) {
            contractor.setContractStart(request.contractStart());
        }
        if (request.contractEnd() != null) {
            contractor.setContractEnd(request.contractEnd());
        }
        if (request.portalEmail() != null) {
            contractor.setPortalEmail(PayrollMapper.trimToNull(request.portalEmail()));
        }
        validateContractWindow(contractor.getContractStart(), contractor.getContractEnd());
        contractor.setUpdatedAt(LocalDateTime.now());
        return ContractorMapper.contractor(contractorRepository.save(contractor));
    }

    @Override
    @Transactional
    public ContractorResponse endContractForActor(String tenantId, String actorEmail,
                                                  String contractorId, ContractorEndRequest request) {
        PayrollContractor contractor = find(tenantId, contractorId);
        if (STATUS_ENDED.equals(contractor.getStatus())) {
            throw ContractorMapper.conflict("Contractor contract is already ended.");
        }
        LocalDate end = request != null ? request.contractEndDate() : null;
        if (end == null) {
            end = contractor.getContractEnd() != null ? contractor.getContractEnd() : LocalDate.now();
        }
        validateContractWindow(contractor.getContractStart(), end);
        contractor.setStatus(STATUS_ENDED);
        contractor.setContractEnd(end);
        contractor.setUpdatedAt(LocalDateTime.now());
        return ContractorMapper.contractor(contractorRepository.save(contractor));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public void deletePayslipsForRun(String tenantId, String runId) {
        payslipRepository.deleteByTenantIdAndPayrollRunId(PayrollMapper.tenant(tenantId), runId);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Eligibility: ACTIVE contractors whose contract window overlaps the
     * run period (a null start/end is open-ended). ENDED contractors are
     * never eligible. Idempotency is PER RUN (Wave S2/V25): a contractor with
     * an existing payslip for (tenant, contractor, this run) is skipped —
     * re-generating the same run cannot double-pay, but a DIFFERENT run for
     * the same period (OFF_CYCLE/BONUS/FINAL_SETTLEMENT) generates its own
     * payslip. Under the unified-run hook that is the desired behaviour; on
     * recalculate the integrator deletes the run's payslips first (see class
     * javadoc). Run-type agnostic: only PAID/LOCKED/REVERSED/CANCELLED runs
     * are refused, so a FINAL_SETTLEMENT run in DRAFT generates.</p>
     */
    @Override
    @Transactional
    public ContractorGenerationSummaryResponse generatePayslipsForRun(String tenantId, String actorEmail,
                                                                      String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollRun run = runRepository.findByTenantIdAndId(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll run"));
        if (run.getPeriodYear() == null || run.getPeriodMonth() == null
                || run.getPeriodMonth() < 1 || run.getPeriodMonth() > 12) {
            throw ContractorMapper.invalid("Payroll run has no valid period.");
        }
        if (run.getStatus() != null
                && GENERATION_REFUSED_RUN_STATUSES.contains(run.getStatus().toUpperCase(Locale.ROOT))) {
            throw ContractorMapper.conflict(
                    "Contractor payslips cannot be generated for a " + run.getStatus() + " run.");
        }
        int year = run.getPeriodYear();
        int month = run.getPeriodMonth();
        LocalDate periodStart = LocalDate.of(year, month, 1);
        LocalDate periodEnd = periodStart.withDayOfMonth(periodStart.lengthOfMonth());
        PayrollRuleConfig config = PayrollEngineConfig.normalizeRuleConfig(
                PayrollRuleConfig.empty(), periodStart);

        List<PayrollContractor> contractors = contractorRepository
                .findByTenantIdAndStatusOrderByContractorCodeAsc(tenant, STATUS_ACTIVE);
        int eligible = 0;
        int generated = 0;
        int skipped = 0;
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalTds = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalEmployerCost = BigDecimal.ZERO;

        for (PayrollContractor contractor : contractors) {
            if (!overlapsPeriod(contractor, periodStart, periodEnd)) {
                continue;
            }
            eligible++;
            if (payslipRepository.existsByTenantIdAndContractorIdAndPayrollRunId(
                    tenant, contractor.getId(), run.getId())) {
                skipped++;
                continue;
            }
            ContractorPayComputation computed = ContractorTdsCalculator.compute(new ContractorPayInput(
                    contractor.getPayRateMonthly(),
                    parseSection(contractor.getTdsSection()),
                    contractor.getTdsRateOverride(),
                    Boolean.TRUE.equals(contractor.getEpfEnabled()),
                    Boolean.TRUE.equals(contractor.getEsiEnabled()),
                    config));
            PayrollContractorPayslip payslip = new PayrollContractorPayslip();
            payslip.setTenantId(tenant);
            payslip.setContractorId(contractor.getId());
            payslip.setPayrollRunId(run.getId());
            payslip.setPeriodYear(year);
            payslip.setPeriodMonth(month);
            payslip.setGross(computed.gross());
            payslip.setTds(computed.tds());
            payslip.setTdsRateApplied(computed.tdsRateApplied());
            payslip.setPfEmployee(computed.pfEmployee());
            payslip.setEsiEmployee(computed.esiEmployee());
            payslip.setTotalDeductions(computed.totalDeductions());
            payslip.setNet(computed.net());
            payslip.setEmployerPf(computed.employerPf());
            payslip.setEmployerEsi(computed.employerEsi());
            payslip.setEdli(computed.edli());
            payslip.setPaymentStatus("PENDING");
            payslip.setPaidDate(null);
            payslip.setCreatedAt(LocalDateTime.now());
            payslipRepository.save(payslip);

            generated++;
            totalGross = totalGross.add(PayrollMapper.zeroIfNull(computed.gross()));
            totalTds = totalTds.add(PayrollMapper.zeroIfNull(computed.tds()));
            totalDeductions = totalDeductions.add(PayrollMapper.zeroIfNull(computed.totalDeductions()));
            totalNet = totalNet.add(PayrollMapper.zeroIfNull(computed.net()));
            totalEmployerCost = totalEmployerCost.add(computed.employerCost());
        }

        return new ContractorGenerationSummaryResponse(
                run.getId(), year, month, eligible, generated, skipped,
                totalGross, totalTds, totalDeductions, totalNet, totalEmployerCost);
    }

    @Override
    public List<ContractorPayslipResponse> listPayslipsForContractorForActor(
            String tenantId, String contractorId, Integer year, Integer month) {
        String tenant = PayrollMapper.tenant(tenantId);
        // 404 before any payslip read: a foreign-tenant id must not even
        // confirm the contractor exists, let alone list rows.
        PayrollContractor contractor = find(tenant, contractorId);
        validatePeriodFilter(year, month);
        List<PayrollContractorPayslip> rows = year == null
                ? payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                        tenant, contractor.getId())
                : payslipRepository
                        .findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
                                tenant, contractor.getId(), year, month);
        return rows.stream().map(ContractorMapper::contractorPayslip).toList();
    }

    @Override
    public List<ContractorPayslipResponse> listPayslipsForRunForActor(String tenantId, String runId) {
        String tenant = PayrollMapper.tenant(tenantId);
        runRepository.findByTenantIdAndId(tenant, runId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll run"));
        return payslipRepository
                .findByTenantIdAndPayrollRunIdOrderByPeriodYearDescPeriodMonthDescContractorIdAsc(tenant, runId)
                .stream().map(ContractorMapper::contractorPayslip).toList();
    }

    @Override
    @Transactional
    public ContractorPortalTokenResponse mintPortalTokenForActor(
            String tenantId, String actorEmail, String contractorId) {
        PayrollContractor contractor = find(tenantId, contractorId);
        String rawToken = ContractorPortalTokens.generateRawToken();
        // Overwriting the hash burns any previously minted token immediately
        // (rotation). Only the SHA-256 digest ever reaches the database.
        // Every mint/rotate (re)sets the expiry to now + TTL (V30, 90 days)
        // — including re-minting a legacy never-expiring token.
        OffsetDateTime expiresAt =
                ContractorPortalTokens.expiryFrom(OffsetDateTime.now());
        contractor.setPortalTokenHash(ContractorPortalTokens.hash(rawToken));
        contractor.setPortalTokenExpiresAt(expiresAt);
        contractor.setUpdatedAt(LocalDateTime.now());
        // Flush BEFORE the bulk revoke below: its @Modifying(clearAutomatically=true)
        // would otherwise discard this unflushed update (Wave BN Gap-C).
        contractorRepository.saveAndFlush(contractor);
        // Rotation burns the long-lived token AND every derivative portal
        // session (V32/U3): a fresh token must be re-exchanged for a new
        // session — sessions minted from a burned/compromised token do
        // not outlive the rotation.
        if (sessionRepository != null) {
            sessionRepository.revokeAllLiveForContractor(
                    contractor.getTenantId(), contractor.getId(), OffsetDateTime.now());
        }
        return new ContractorPortalTokenResponse(contractor.getId(), rawToken, expiresAt);
    }

    @Override
    public List<ContractorPayslipResponse> listOwnPayslipsByPortalToken(
            String rawToken, Integer year, Integer month) {
        PayrollContractor contractor = resolveContractorByPortalToken(rawToken);
        bindTenantRls(contractor.getTenantId());
        validatePeriodFilter(year, month);
        return ownPayslips(contractor.getTenantId(), contractor.getId(), year, month);
    }

    @Override
    @Transactional
    public ContractorSessionExchangeResponse exchangePortalSession(String rawPortalToken) {
        // Same resolution (and the same generic 403) as the token view:
        // hash lookup, V30 expiry incl. legacy NULL. The exchange NEVER
        // returns payslip data and NEVER burns/rotates the portal token —
        // the contractor row is left untouched, so the token self-view
        // keeps working after a session is created.
        PayrollContractor contractor = resolveContractorByPortalToken(rawPortalToken);
        bindTenantRls(contractor.getTenantId());
        if (sessionRepository == null) {
            throw notWired("Contractor portal sessions");
        }
        return mintSession(contractor);
    }

    @Override
    @Transactional
    public ContractorPortalPasswordResponse setPortalPasswordForActor(
            String tenantId, String actorEmail, String contractorId,
            ContractorPortalPasswordRequest request) {
        PayrollContractor contractor = find(tenantId, contractorId);
        String password = request == null ? null : request.password();
        if (password == null || password.length() < 8
                || !password.chars().anyMatch(Character::isLetter)
                || !password.chars().anyMatch(Character::isDigit)) {
            throw ContractorMapper.invalid(
                    "Portal password must be at least 8 characters and contain a letter and a digit.");
        }
        if (passwordHasher == null) {
            throw notWired("Contractor portal password");
        }
        OffsetDateTime now = OffsetDateTime.now();
        contractor.setPortalPasswordHash(passwordHasher.hash(password));
        contractor.setPortalPasswordSetAt(now);
        contractorRepository.save(contractor);
        return new ContractorPortalPasswordResponse(contractor.getId(), now);
    }

    @Override
    @Transactional
    public ContractorSessionExchangeResponse exchangePortalSessionByPassword(
            String tenantId, String contractorCode, String password) {
        // Every failure answers the SAME generic 403 as the session/token
        // exchanges (PASSWORD_LOGIN_FORBIDDEN_MESSAGE == the session message):
        // unresolved host tenant, unknown code, unset password, wrong
        // password. A dummy verification keeps the timing uniform whether or
        // not the contractor/password exists.
        if (passwordHasher == null) {
            throw notWired("Contractor portal password");
        }
        String tenant = PayrollMapper.trimToNull(tenantId);
        String code = PayrollMapper.trimToNull(contractorCode);
        PayrollContractor contractor = tenant == null || code == null ? null
                : contractorRepository.findByTenantIdAndContractorCode(tenant, code).orElse(null);
        String storedHash = contractor == null ? null : contractor.getPortalPasswordHash();
        if (storedHash == null) {
            passwordHasher.verifyAgainstDummy(password == null ? "" : password);
            throw ContractorMapper.forbidden(PASSWORD_LOGIN_FORBIDDEN_MESSAGE);
        }
        if (password == null || !passwordHasher.matches(password, storedHash)) {
            throw ContractorMapper.forbidden(PASSWORD_LOGIN_FORBIDDEN_MESSAGE);
        }
        if (sessionRepository == null) {
            throw notWired("Contractor portal sessions");
        }
        bindTenantRls(contractor.getTenantId());
        return mintSession(contractor);
    }

    /** Creates one V32 12h session row for the contractor; raw token returned once. Shared by both exchanges. */
    private ContractorSessionExchangeResponse mintSession(PayrollContractor contractor) {
        String rawSessionToken = ContractorPortalTokens.generateRawToken();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = ContractorPortalTokens.sessionExpiryFrom(now);
        PayrollContractorSession session = new PayrollContractorSession();
        // Tenant is derived from the contractor row and stamped on the
        // session; every later session read scopes payslips by it.
        session.setTenantId(contractor.getTenantId());
        session.setContractorId(contractor.getId());
        session.setTokenHash(ContractorPortalTokens.hash(rawSessionToken));
        session.setExpiresAt(expiresAt);
        session.setCreatedAt(now);
        sessionRepository.save(session);
        return new ContractorSessionExchangeResponse(rawSessionToken, contractor.getName(), expiresAt);
    }

    @Override
    @Transactional
    public List<ContractorPayslipResponse> listOwnPayslipsByPortalSession(
            String rawSessionToken, Integer year, Integer month) {
        PayrollContractorSession session = resolveLiveSession(rawSessionToken);
        bindTenantRls(session.getTenantId());
        validatePeriodFilter(year, month);
        // Best-effort last-used touch: bookkeeping only — it never extends
        // the fixed expiry and a touch failure must not fail the read.
        try {
            session.setLastUsedAt(OffsetDateTime.now());
            sessionRepository.save(session);
        } catch (RuntimeException ignored) {
            // Best-effort by contract (see javadoc): swallow and serve the read.
        }
        return ownPayslips(session.getTenantId(), session.getContractorId(), year, month);
    }

    @Override
    @Transactional
    public ContractorSessionLogoutResponse logoutPortalSession(String rawSessionToken) {
        if (PayrollMapper.trimToNull(rawSessionToken) == null) {
            throw ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE);
        }
        if (sessionRepository == null) {
            throw notWired("Contractor portal sessions");
        }
        PayrollContractorSession session = sessionRepository
                .findByTokenHash(ContractorPortalTokens.hash(rawSessionToken.trim()))
                .orElseThrow(() -> ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE));
        bindTenantRls(session.getTenantId());
        // Idempotent for a known session: only the first logout stamps
        // revoked_at; repeats (even after expiry) succeed as no-ops.
        // Unknown tokens keep the generic 403, identical to the view's.
        if (session.getRevokedAt() == null) {
            session.setRevokedAt(OffsetDateTime.now());
            sessionRepository.save(session);
        }
        return new ContractorSessionLogoutResponse(true);
    }

    @Override
    @Transactional
    public ContractorResponse createContractorFromEmployeeForActor(
            String tenantId, String actorEmail, String employeeId, ContractorFromEmployeeRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String sourceEmployeeId = PayrollMapper.trimToNull(employeeId);
        if (sourceEmployeeId == null) {
            throw ContractorMapper.invalid("Employee id is required.");
        }
        if (request == null) {
            throw ContractorMapper.invalid("Contractor payload is required.");
        }
        BigDecimal payRate = request.payRateMonthly();
        if (payRate == null || payRate.signum() < 0) {
            throw ContractorMapper.invalid("Pay rate monthly must be zero or greater.");
        }
        ContractorTdsSection section = parseSection(request.tdsSection());
        String method = ContractorMapper.paymentMethod(request.paymentMethod(), false);
        if (contractorSourcePort == null) {
            throw notWired("Contractor from-employee create");
        }
        // Tenant-scoped live-employee lookup: unknown, foreign-tenant and
        // soft-deleted ids are all empty here -> the same 404.
        ContractorSourcePort.ContractorSourceFacts facts = contractorSourcePort
                .fetch(tenant, sourceEmployeeId)
                .orElseThrow(() -> PayrollMapper.notFound("Employee"));
        String name = PayrollMapper.trimToNull(facts.fullName());
        if (name == null) {
            throw ContractorMapper.invalid("Source employee has no name to copy to a contractor.");
        }
        if (contractorRepository.existsByTenantIdAndSourceEmployeeIdAndStatusNot(
                tenant, sourceEmployeeId, STATUS_ENDED)) {
            throw ContractorMapper.conflict(
                    "An active contractor already exists for this employee.");
        }
        String code = request.contractorCode() == null ? null : PayrollMapper.trimToNull(request.contractorCode());
        if (code == null) {
            code = nextContractorCode(tenant);
        } else if (contractorRepository.existsByTenantIdAndContractorCode(tenant, code)) {
            throw ContractorMapper.conflict("A contractor with this code already exists.");
        }
        // Contract window: explicit start wins; otherwise the employee's
        // joining date (parsed defensively — blank/unparseable stays
        // open-ended rather than failing the copy).
        LocalDate contractStart = request.contractStart() != null
                ? request.contractStart()
                : parseJoiningDate(facts.joiningDate());
        validateContractWindow(contractStart, request.contractEnd());

        PayrollContractor contractor = new PayrollContractor();
        contractor.setTenantId(tenant);
        contractor.setContractorCode(code);
        contractor.setName(name);
        contractor.setEmail(PayrollMapper.trimToNull(facts.email()));
        contractor.setPhone(PayrollMapper.trimToNull(facts.phone()));
        contractor.setPan(PayrollMapper.trimToNull(facts.pan()));
        // Full account number is persisted for disbursement (same trust as
        // direct create) but NEVER mapped into ContractorResponse — only
        // the derived last-4 leaves the service layer.
        String accountNumber = PayrollMapper.trimToNull(facts.bankAccountNumber());
        contractor.setBankAccountNumber(accountNumber);
        contractor.setBankAccountLast4(ContractorMapper.bankAccountLast4(accountNumber));
        contractor.setBankIfsc(PayrollMapper.trimToNull(facts.ifscCode()));
        contractor.setBankName(PayrollMapper.trimToNull(facts.bankName()));
        contractor.setPayRateMonthly(payRate);
        contractor.setPaymentMethod(method == null ? ContractorMapper.DEFAULT_PAYMENT_METHOD : method);
        contractor.setTdsSection(section.name());
        contractor.setTdsRateOverride(null);
        contractor.setEpfEnabled(Boolean.TRUE.equals(request.epfEnabled()));
        contractor.setEsiEnabled(Boolean.TRUE.equals(request.esiEnabled()));
        contractor.setUan(PayrollMapper.trimToNull(facts.uan()));
        contractor.setEsiNumber(PayrollMapper.trimToNull(facts.esiNumber()));
        contractor.setDepartmentId(PayrollMapper.trimToNull(facts.departmentId()));
        contractor.setDesignationId(PayrollMapper.trimToNull(facts.designationId()));
        contractor.setManagerEmployeeId(PayrollMapper.trimToNull(facts.managerId()));
        contractor.setContractStart(contractStart);
        contractor.setContractEnd(request.contractEnd());
        contractor.setStatus(STATUS_ACTIVE);
        // No portalEmail in the from-employee body: the employee's own
        // email is the delivery address of record.
        contractor.setPortalEmail(PayrollMapper.trimToNull(facts.email()));
        contractor.setSourceEmployeeId(sourceEmployeeId);
        LocalDateTime now = LocalDateTime.now();
        contractor.setCreatedAt(now);
        contractor.setUpdatedAt(now);
        return ContractorMapper.contractor(contractorRepository.save(contractor));
    }

    /** Switches the open transaction to the resolved contractor's tenant RLS scope; no-op in plain unit tests. */
    private void bindTenantRls(String tenantId) {
        if (rlsBinder != null) {
            rlsBinder.bindCurrentTransaction(tenantId);
        }
    }

    /** Shared own-payslips read (token view + session view): tenant always comes from the resolved credential row. */
    private List<ContractorPayslipResponse> ownPayslips(String tenantId, String contractorId,
                                                          Integer year, Integer month) {
        List<PayrollContractorPayslip> rows = year == null
                ? payslipRepository.findByTenantIdAndContractorIdOrderByPeriodYearDescPeriodMonthDesc(
                        tenantId, contractorId)
                : payslipRepository
                        .findByTenantIdAndContractorIdAndPeriodYearAndPeriodMonthOrderByPeriodYearDescPeriodMonthDesc(
                                tenantId, contractorId, year, month);
        return rows.stream().map(ContractorMapper::contractorPayslip).toList();
    }

    /**
     * Portal-token resolution shared by the token view and the session
     * exchange: hash lookup, never a plaintext comparison; the empty
     * result answers the same generic 403 as a blank token so existence
     * never leaks. Expired token (V30) answers the SAME generic 403 —
     * checked only after the hash resolves, so expiry never leaks.
     * NULL expiry = legacy minted before V30: never expires until rotated.
     */
    private PayrollContractor resolveContractorByPortalToken(String rawToken) {
        if (PayrollMapper.trimToNull(rawToken) == null) {
            throw ContractorMapper.forbidden(PORTAL_TOKEN_FORBIDDEN_MESSAGE);
        }
        PayrollContractor contractor = contractorRepository
                .findByPortalTokenHash(ContractorPortalTokens.hash(rawToken.trim()))
                .orElseThrow(() -> ContractorMapper.forbidden(PORTAL_TOKEN_FORBIDDEN_MESSAGE));
        if (ContractorPortalTokens.isExpired(
                contractor.getPortalTokenExpiresAt(), OffsetDateTime.now())) {
            throw ContractorMapper.forbidden(PORTAL_TOKEN_FORBIDDEN_MESSAGE);
        }
        return contractor;
    }

    /**
     * Session resolution for the session view: every failure mode
     * (missing/unknown/expired/revoked) throws the SAME generic 403 —
     * checked against the stored row in an order that reveals nothing.
     */
    private PayrollContractorSession resolveLiveSession(String rawSessionToken) {
        if (PayrollMapper.trimToNull(rawSessionToken) == null) {
            throw ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE);
        }
        if (sessionRepository == null) {
            throw notWired("Contractor portal sessions");
        }
        PayrollContractorSession session = sessionRepository
                .findByTokenHash(ContractorPortalTokens.hash(rawSessionToken.trim()))
                .orElseThrow(() -> ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE));
        if (session.getRevokedAt() != null) {
            throw ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE);
        }
        // expires_at is NOT NULL (V32); at/after it the session is dead.
        if (ContractorPortalTokens.isExpired(session.getExpiresAt(), OffsetDateTime.now())) {
            throw ContractorMapper.forbidden(SESSION_FORBIDDEN_MESSAGE);
        }
        return session;
    }

    /** Next CON-&lt;n&gt; contractor code (max existing + 1, zero-padded to 4), skipping any code already taken. */
    private String nextContractorCode(String tenant) {
        long max = 0;
        List<String> existing = contractorRepository.findAllContractorCodesByTenantId(tenant);
        if (existing != null) {
            for (String existingCode : existing) {
                String trimmed = PayrollMapper.trimToNull(existingCode);
                if (trimmed == null) {
                    continue;
                }
                var m = CONTRACTOR_CODE_RE.matcher(trimmed);
                if (m.matches()) {
                    max = Math.max(max, Long.parseLong(m.group(1)));
                }
            }
        }
        String candidate = "CON-" + String.format("%04d", max + 1);
        while (contractorRepository.existsByTenantIdAndContractorCode(tenant, candidate)) {
            max++;
            candidate = "CON-" + String.format("%04d", max + 1);
        }
        return candidate;
    }

    /** Employee joining-date default: ISO date or null (blank/unparseable/absent stays open-ended). */
    private static LocalDate parseJoiningDate(String raw) {
        String value = PayrollMapper.trimToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** Legacy-wiring refusal (501) for the V32 paths when their beans were not injected. */
    private static BusinessException notWired(String feature) {
        return new BusinessException(ErrorCodes.INTERNAL_ERROR, 501,
                feature + " is not wired in this deployment.");
    }

    /** Optional period filter: year+month together or neither; month must be 1-12. */
    private static void validatePeriodFilter(Integer year, Integer month) {
        if ((year == null) != (month == null)) {
            throw ContractorMapper.invalid("Year and month must be supplied together.");
        }
        if (month != null && (month < 1 || month > 12)) {
            throw ContractorMapper.invalid("Month must be between 1 and 12.");
        }
    }

    private PayrollContractor find(String tenantId, String contractorId) {
        return contractorRepository.findByTenantIdAndId(PayrollMapper.tenant(tenantId), contractorId)
                .orElseThrow(() -> PayrollMapper.notFound("Contractor"));
    }

    private static boolean overlapsPeriod(PayrollContractor contractor, LocalDate periodStart, LocalDate periodEnd) {
        if (contractor.getContractStart() != null && contractor.getContractStart().isAfter(periodEnd)) {
            return false;
        }
        return contractor.getContractEnd() == null || !contractor.getContractEnd().isBefore(periodStart);
    }

    private static ContractorTdsSection parseSection(String raw) {
        try {
            return ContractorTdsSection.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw ContractorMapper.invalid(
                    "TDS section must be NONE, TECHNICAL_194J or PROFESSIONAL_194J.");
        }
    }

    private static void validateContractWindow(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw ContractorMapper.invalid("Contract end date cannot be before contract start date.");
        }
    }
}
