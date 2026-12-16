package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Implementation of {@link LeaveBalanceService} — port of TS
 * {@code services/leave-balance.service.server.ts}.
 *
 * <p>Rules mirrored: tenant ONLY from the actor context; default year = the
 * current leave year in the tenant timezone; without {@code leave:read_all}
 * the caller only ever sees their own balances (an {@code employeeId} query
 * param is ignored cross-user, and a caller with no employee profile is
 * rejected); each row's {@code carriedForward} is the read-time computed
 * allowance (contiguous prior-year chain, ≤ {@value LeaveAccrualService#CARRY_FORWARD_MAX_YEARS_BACK}
 * years back, pending NOT deducted, capped by the type's
 * {@code carryForwardCap}, only for carry-forward types — never the stored
 * column) and {@code available = max(0, entitled + carriedForward − used − pending)}.
 *
 * <p>Deferred (cross-module, not faked): employee existence check for a
 * {@code read_all} target and {@code employeeName}/{@code employeeCode} come
 * from the employees module, which this module must not import — those DTO
 * fields are returned as {@code null} until that port lands.
 */
@Service
public class LeaveBalanceServiceImpl implements LeaveBalanceService {

    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveAccrualService leaveAccrualService;
    /**
     * V16 eligibility read path; null in plain unit-test construction, in
     * which case no row is ever hidden for eligibility (pre-V16 visibility).
     */
    private final LeaveEmployeeFactsReader employeeFactsReader;
    /** Optional employees-module profile facts: enriches employeeName/employeeCode on rows. */
    private EmployeeProfilePort employeeProfilePort;

    @Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    @Autowired
    public LeaveBalanceServiceImpl(LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveAccrualService leaveAccrualService,
                                   LeaveEmployeeFactsReader employeeFactsReader) {
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveAccrualService = leaveAccrualService;
        this.employeeFactsReader = employeeFactsReader;
    }

    /** Pre-V16 construction (no employee read path): kept for existing callers/tests. */
    public LeaveBalanceServiceImpl(LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveAccrualService leaveAccrualService) {
        this(leaveBalanceRepository, leaveAccrualService, null);
    }

    @Override
    @Transactional(readOnly = true)
    public LeaveBalancesResponse getLeaveBalances(LeaveActorContext ctx, LeaveBalanceQuery query) {
        String tenantId = LeaveTypeServiceImpl.requireTenant(ctx);
        int requestedYear = query != null && query.year() != null ? query.year() : currentLeaveYear(ctx);
        boolean readAll = hasPermission(ctx, "leave:read_all");

        String targetEmployeeId;
        if (readAll) {
            targetEmployeeId = query == null ? null : query.employeeId();
        } else {
            if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
                throw new BusinessException("Your account is not linked to an employee profile.");
            }
            targetEmployeeId = ctx.employeeId();
        }

        List<LeaveBalance> balances = targetEmployeeId != null
                ? leaveBalanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                        tenantId, requestedYear, targetEmployeeId)
                : leaveBalanceRepository.findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(
                        tenantId, requestedYear);
        if (balances == null) {
            balances = List.of();
        }

        // V16 eligibility visibility: rows for a known employee who is
        // ineligible for the type (as of today, tenant zone) are EXCLUDED
        // from the response. Unknown facts (no reader / no employee row)
        // preserve the row -- pre-V16 visibility -- so historical balances
        // never silently vanish because the read path is missing.
        java.util.Map<String, LeaveEmployeeFacts> factsByEmployee = java.util.Map.of();
        if (employeeFactsReader != null) {
            Set<String> employeeIds = new HashSet<>();
            for (LeaveBalance b : balances) {
                if (b != null && b.getEmployeeId() != null) {
                    employeeIds.add(b.getEmployeeId());
                }
            }
            java.util.Map<String, LeaveEmployeeFacts> fetched =
                    employeeFactsReader.findByIds(tenantId, employeeIds);
            if (fetched != null) {
                factsByEmployee = fetched;
            }
        }
        LocalDate today = todayInZone(ctx == null ? null : ctx.timezone());

        // Batched employees-module profiles (names/codes) for the page.
        java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profiles = java.util.Map.of();
        if (employeeProfilePort != null) {
            Set<String> ids = new HashSet<>();
            for (LeaveBalance b : balances) {
                if (b != null && b.getEmployeeId() != null) {
                    ids.add(b.getEmployeeId());
                }
            }
            if (!ids.isEmpty()) {
                try {
                    java.util.Map<String, EmployeeProfilePort.EmployeeProfile> found =
                            employeeProfilePort.profilesById(tenantId, ids);
                    if (found != null) {
                        profiles = found;
                    }
                } catch (RuntimeException ignored) {
                    // Enrichment only: a failed lookup leaves the name fields null.
                }
            }
        }

        List<LeaveBalanceDTO> rows = new ArrayList<>();
        for (LeaveBalance balance : balances) {
            if (balance == null) {
                continue;
            }
            LeaveType type = balance.getLeaveType();
            String typeId = typeIdOf(balance, type);
            LeaveEmployeeFacts facts = factsByEmployee.get(balance.getEmployeeId());
            if (facts != null && type != null
                    && !LeaveEligibilityPolicy.parseLenient(type.getEligibilityJson()).isEligible(facts, today)) {
                continue;
            }
            BigDecimal carriedForward = carriedForwardOf(tenantId, balance, type, typeId);
            BigDecimal entitled = balance.getEntitled() == null ? BigDecimal.ZERO : balance.getEntitled();
            BigDecimal used = balance.getUsed() == null ? BigDecimal.ZERO : balance.getUsed();
            BigDecimal pending = balance.getPending() == null ? BigDecimal.ZERO : balance.getPending();
            BigDecimal availableRaw = entitled.add(carriedForward).subtract(used).subtract(pending);
            // V16: types allowing negative balances report the raw (possibly
            // negative) availability; all others keep the pre-V16 floor of 0.
            BigDecimal available = Boolean.TRUE.equals(type == null ? null : type.getAllowNegativeBalance())
                    ? availableRaw
                    : availableRaw.max(BigDecimal.ZERO);
            BigDecimal encashDays = encashmentEligibleDays(type, availableRaw);
            EmployeeProfilePort.EmployeeProfile profile = profiles.get(balance.getEmployeeId());
            rows.add(new LeaveBalanceDTO(
                    balance.getEmployeeId(),
                    profile == null || profile.displayName() == null || profile.displayName().isBlank()
                            ? null : profile.displayName(),
                    profile == null ? null : profile.employeeCode(),
                    typeId,
                    type == null ? null : type.getName(),
                    type == null ? null : type.getColorKey(),
                    balance.getYear(),
                    entitled,
                    used,
                    pending,
                    carriedForward,
                    available,
                    encashDays,
                    encashDays.signum() > 0));
        }
        return new LeaveBalancesResponse(rows, requestedYear);
    }

    /**
     * V16 encashment preview (retained-minimum semantics): encashable =
     * clamp(availableRaw - minBalanceDays, 0, maxDays). Types that are not
     * encashment-eligible preview 0. Preview only -- no payout (FNF
     * consumption is a later workstream).
     */
    static BigDecimal encashmentEligibleDays(LeaveType type, BigDecimal availableRaw) {
        if (type == null || !Boolean.TRUE.equals(type.getEncashmentEligible())) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal available = availableRaw == null ? BigDecimal.ZERO : availableRaw;
        BigDecimal minRetained = type.getEncashmentMinBalanceDays() == null
                ? BigDecimal.ZERO : type.getEncashmentMinBalanceDays().max(BigDecimal.ZERO);
        BigDecimal days = available.subtract(minRetained).max(BigDecimal.ZERO);
        if (type.getEncashmentMaxDays() != null) {
            days = days.min(type.getEncashmentMaxDays().max(BigDecimal.ZERO));
        }
        return days.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private BigDecimal carriedForwardOf(String tenantId, LeaveBalance balance, LeaveType type, String typeId) {
        if (type == null || !Boolean.TRUE.equals(type.getCarryForward()) || typeId == null
                || balance.getEmployeeId() == null || balance.getYear() == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        int targetYear = balance.getYear();
        Set<Integer> years = new HashSet<>();
        for (int back = 1; back <= LeaveAccrualService.CARRY_FORWARD_MAX_YEARS_BACK; back++) {
            years.add(targetYear - back);
        }
        Collection<Integer> yearParam = years;
        List<LeaveBalance> chainRows = leaveBalanceRepository
                .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
                        tenantId, balance.getEmployeeId(), typeId, yearParam);
        List<CarryForwardChainRow> rows = new ArrayList<>();
        if (chainRows != null) {
            for (LeaveBalance row : chainRows) {
                if (row != null) {
                    rows.add(new CarryForwardChainRow(
                            row.getYear(), row.getEntitled(), row.getUsed(), row.getCarriedForward()));
                }
            }
        }
        // V16: subtract EXPIRED carry-forward written by the expiry job.
        Set<Integer> expiryYears = new HashSet<>(years);
        expiryYears.add(targetYear);
        return leaveAccrualService.carriedForwardFromChain(
                rows, targetYear, type.getCarryForwardCap(), LeaveAccrualService.CARRY_FORWARD_MAX_YEARS_BACK,
                leaveAccrualService.expiredCarryForwardByYear(tenantId, balance.getEmployeeId(), typeId, expiryYears));
    }

    static String typeIdOf(LeaveBalance balance, LeaveType type) {
        if (balance.getLeaveTypeId() != null) {
            return balance.getLeaveTypeId();
        }
        return type == null ? null : type.getId();
    }

    static boolean hasPermission(LeaveActorContext ctx, String permission) {
        // OWNER wildcard ("*") honoured like CurrentUserProvider routes:
        // without it OWNER actors were rejected by leave approve/read gates.
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    private int currentLeaveYear(LeaveActorContext ctx) {
        String today = todayInZone(ctx == null ? null : ctx.timezone()).toString();
        return leaveAccrualService.leaveYearOf(
                today,
                ctx == null ? null : ctx.leaveYearType(),
                ctx == null ? null : ctx.leaveYearStartMonth());
    }

    /** Today in the tenant zone (TS {@code todayInTimezone}); invalid/missing zone → Asia/Kolkata (Prisma Tenant default). */
    static LocalDate todayInZone(String timezone) {
        ZoneId zone;
        try {
            zone = (timezone == null || timezone.isBlank()) ? ZoneId.of("Asia/Kolkata") : ZoneId.of(timezone);
        } catch (RuntimeException ex) {
            zone = ZoneId.of("Asia/Kolkata");
        }
        return LocalDate.now(zone);
    }
}
