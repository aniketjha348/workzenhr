package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Platform-admin-owned adapter for {@link TenantDirectoryPort}: display facts
 * straight from the {@code tenant} table. Deliberately read-only and
 * field-bounded — no owner email, no settings, no credentials.
 */
@Component
@Transactional(readOnly = true)
public class TenantDirectoryAdapter implements TenantDirectoryPort {

    /** Status kept out of name search (TS directory default). */
    private static final String DELETED = "DELETED";

    private final TenantRepository tenantRepository;

    public TenantDirectoryAdapter(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Override
    public Optional<TenantDirectoryEntry> findById(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findById(tenantId).map(TenantDirectoryAdapter::toEntry);
    }

    @Override
    public List<TenantDirectoryEntry> findByIds(Collection<String> tenantIds) {
        if (tenantIds == null || tenantIds.isEmpty()) {
            return List.of();
        }
        List<Tenant> tenants = tenantRepository.findAllById(tenantIds);
        if (tenants == null || tenants.isEmpty()) {
            return List.of();
        }
        List<TenantDirectoryEntry> entries = new ArrayList<>(tenants.size());
        for (Tenant tenant : tenants) {
            if (tenant != null) {
                entries.add(toEntry(tenant));
            }
        }
        return entries;
    }

    @Override
    public Optional<TenantDirectoryEntry> findBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findBySlugIgnoreCase(slug.trim())
                .filter(tenant -> !DELETED.equalsIgnoreCase(tenant.getStatus()))
                .map(TenantDirectoryAdapter::toEntry);
    }

    @Override
    public List<String> findIdsByNameContains(String search, int limit) {
        if (search == null || search.isBlank()) {
            return List.of();
        }
        int cappedLimit = Math.max(1, Math.min(limit, 500));
        List<Tenant> tenants = tenantRepository
                .findByNameContainingIgnoreCaseAndStatusNot(search.trim(), DELETED,
                        PageRequest.of(0, cappedLimit))
                .getContent();
        List<String> ids = new ArrayList<>(tenants.size());
        for (Tenant tenant : tenants) {
            if (tenant != null && tenant.getId() != null) {
                ids.add(tenant.getId());
            }
        }
        return ids;
    }

    @Override
    public List<String> activeTenantIds(int limit) {
        int cappedLimit = Math.max(1, Math.min(limit, 10_000));
        List<Tenant> tenants = tenantRepository
                .findByStatusNot(DELETED, PageRequest.of(0, cappedLimit))
                .getContent();
        List<String> ids = new ArrayList<>(tenants.size());
        for (Tenant tenant : tenants) {
            if (tenant != null && tenant.getId() != null) {
                ids.add(tenant.getId());
            }
        }
        return ids;
    }

    private static TenantDirectoryEntry toEntry(Tenant tenant) {
        return new TenantDirectoryEntry(tenant.getId(), tenant.getName(), tenant.getSlug(),
                tenant.getLogoText(), tenant.getBrandColor(), tenant.getStatus());
    }
}
