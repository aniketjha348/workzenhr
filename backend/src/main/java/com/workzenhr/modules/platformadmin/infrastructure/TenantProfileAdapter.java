package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * DB-backed {@link TenantProfilePort} over the platformadmin-owned tenant row.
 * Lives here so the tenant foundation never imports a business module.
 */
@Component
public class TenantProfileAdapter implements TenantProfilePort {

    private final TenantRepository tenantRepository;

    public TenantProfileAdapter(TenantRepository tenantRepository) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository, "tenantRepository must not be null");
    }

    @Override
    public Optional<TenantProfile> findById(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findById(tenantId).map(TenantProfileAdapter::toProfile);
    }

    private static TenantProfile toProfile(Tenant tenant) {
        List<Integer> weeklyOffDays = tenant.getWeeklyOffDays() == null
                ? null
                : Arrays.asList(tenant.getWeeklyOffDays());
        return new TenantProfile(
                tenant.getId(),
                tenant.getName(),
                tenant.getIndustry(),
                tenant.getAbout(),
                weeklyOffDays,
                tenant.getTimezone(),
                tenant.getLeaveYearType(),
                tenant.getLeaveYearStartMonth(),
                tenant.isAllowCrossYearLeave());
    }
}
