package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import com.workzenhr.platform.tenant.TenantOrganizationPort;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * DB-backed {@link TenantOrganizationPort} over the platformadmin-owned
 * tenant row. Lives here so the tenant foundation never imports a business
 * module, and settings/leave never import the {@link Tenant} entity.
 * {@code save} applies only editable profile fields (null = leave
 * unchanged) and never overwrites id/slug/status/createdAt.
 */
@Component
public class TenantOrganizationAdapter implements TenantOrganizationPort {

    private final TenantRepository tenantRepository;

    public TenantOrganizationAdapter(TenantRepository tenantRepository) {
        this.tenantRepository =
                Objects.requireNonNull(tenantRepository, "tenantRepository must not be null");
    }

    @Override
    public Optional<TenantOrganizationData> findById(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findById(tenantId).map(TenantOrganizationAdapter::toData);
    }

    @Override
    public Optional<TenantOrganizationData> save(TenantOrganizationData data) {
        if (data == null) {
            return Optional.empty();
        }
        String tenantId = data.tenantId() != null && !data.tenantId().isBlank()
                ? data.tenantId()
                : data.id();
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        Optional<Tenant> found = tenantRepository.findById(tenantId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Tenant tenant = found.get();
        if (data.name() != null) {
            tenant.setName(data.name());
        }
        if (data.industry() != null) {
            tenant.setIndustry(data.industry());
        }
        if (data.companySize() != null) {
            tenant.setCompanySize(data.companySize());
        }
        if (data.about() != null) {
            tenant.setAbout(data.about());
        }
        if (data.logoText() != null) {
            tenant.setLogoText(data.logoText());
        }
        if (data.brandColor() != null) {
            tenant.setBrandColor(data.brandColor());
        }
        if (data.weeklyOffDays() != null) {
            tenant.setWeeklyOffDays(data.weeklyOffDays().toArray(new Integer[0]));
        }
        if (data.timezone() != null) {
            tenant.setTimezone(data.timezone());
        }
        if (data.leaveYearType() != null) {
            tenant.setLeaveYearType(data.leaveYearType());
        }
        if (data.leaveYearStartMonth() != null) {
            tenant.setLeaveYearStartMonth(data.leaveYearStartMonth());
        }
        if (data.allowCrossYearLeave() != null) {
            tenant.setAllowCrossYearLeave(data.allowCrossYearLeave());
        }
        if (data.taxDeclarationLockDayMonth() != null) {
            tenant.setTaxDeclarationLockDayMonth(data.taxDeclarationLockDayMonth());
        }
        tenant.setUpdatedAt(Instant.now());
        Tenant saved = tenantRepository.save(tenant);
        return Optional.of(toData(saved != null ? saved : tenant));
    }

    private static TenantOrganizationData toData(Tenant tenant) {
        List<Integer> weeklyOffDays = tenant.getWeeklyOffDays() == null
                ? null
                : Arrays.asList(tenant.getWeeklyOffDays());
        return new TenantOrganizationData(
                tenant.getId(),
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getIndustry(),
                tenant.getCompanySize(),
                tenant.getAbout(),
                tenant.getLogoText(),
                tenant.getBrandColor(),
                weeklyOffDays,
                tenant.getTimezone(),
                tenant.getLeaveYearType(),
                tenant.getLeaveYearStartMonth(),
                tenant.isAllowCrossYearLeave(),
                tenant.getTaxDeclarationLockDayMonth(),
                tenant.getStatus(),
                tenant.getCreatedAt());
    }
}
