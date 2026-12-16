package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.application.LeaveEligibilityPolicy;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.LeaveDefaultsPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leave-owned adapter for {@link LeaveDefaultsPort}: seeds a new workspace
 * with three editable leave types (Casual 12, Sick 8, Earned 15) so employees
 * can request leave immediately.
 *
 * <p>Idempotent and non-destructive: if the tenant already has any live leave
 * type, nothing is created. All types are unrestricted, paid and
 * approval-required — the same defaults the manual create screen applies.
 */
@Component
public class LeaveDefaultsPortAdapter implements LeaveDefaultsPort {

    private final LeaveTypeRepository leaveTypeRepository;

    public LeaveDefaultsPortAdapter(LeaveTypeRepository leaveTypeRepository) {
        this.leaveTypeRepository = leaveTypeRepository;
    }

    @Override
    @Transactional
    public List<SeededLeaveType> seedDefaults(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        if (!leaveTypeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId).isEmpty()) {
            return List.of();
        }
        List<SeededLeaveType> seeded = new ArrayList<>();
        seeded.add(create(tenantId, "Casual Leave", "CASUAL", 12, "amber",
                "Short-notice personal leave."));
        seeded.add(create(tenantId, "Sick Leave", "SICK", 8, "rose",
                "Medical leave; certificate may be requested by HR."));
        seeded.add(create(tenantId, "Earned Leave", "EARNED", 15, "emerald",
                "Planned annual leave accrued for the year."));
        return List.copyOf(seeded);
    }

    private SeededLeaveType create(String tenantId, String name, String code, int quota,
                                   String colorKey, String description) {
        LeaveType type = new LeaveType();
        type.setTenantId(tenantId);
        type.setName(name);
        type.setCode(code);
        type.setAnnualQuota(quota);
        type.setIsPaid(Boolean.TRUE);
        type.setRequiresApproval(Boolean.TRUE);
        type.setCarryForward(Boolean.FALSE);
        type.setAccrualModel("UPFRONT");
        type.setAccrualAmount(java.math.BigDecimal.ZERO);
        type.setColorKey(colorKey);
        type.setDescription(description);
        type.setEligibilityJson(LeaveEligibilityPolicy.UNRESTRICTED.toCanonicalJson());
        type.setSandwichPolicy("NONE");
        type.setEncashmentEligible(Boolean.FALSE);
        type.setAllowNegativeBalance(Boolean.FALSE);
        Instant now = Instant.now();
        type.setCreatedAt(now);
        type.setUpdatedAt(now);
        leaveTypeRepository.save(type);
        return new SeededLeaveType(code, name);
    }
}
