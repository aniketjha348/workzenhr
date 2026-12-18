package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Spring Data port of {@code tenant.repository.server.ts} (platform-owned queries only). */
public interface TenantRepository extends JpaRepository<Tenant, String> {

    Optional<Tenant> findBySlug(String slug);

    Optional<Tenant> findBySlugIgnoreCase(String slug);

    boolean existsBySlug(String slug);

    boolean existsBySlugIgnoreCase(String slug);

    /**
     * Directory list with an exact status filter plus a contains-search over
     * name/slug/ownerEmail (TS {@code listTenants} {@code OR} clause). The
     * caller passes a pre-wrapped {@code %term%} pattern ("%" matches all).
     */
    @Query("select t from Tenant t where t.status = :status and "
            + "(lower(t.name) like :pattern or lower(t.slug) like :pattern "
            + "or lower(t.ownerEmail) like :pattern)")
    Page<Tenant> findByStatusAndSearchPattern(
            @Param("status") String status, @Param("pattern") String pattern, Pageable pageable);

    /** Same search with every status except {@code status} (directory default excludes DELETED). */
    @Query("select t from Tenant t where t.status <> :status and "
            + "(lower(t.name) like :pattern or lower(t.slug) like :pattern "
            + "or lower(t.ownerEmail) like :pattern)")
    Page<Tenant> findByStatusNotAndSearchPattern(
            @Param("status") String status, @Param("pattern") String pattern, Pageable pageable);

    /** Directory list restricted to a tenant-id set (planKey filter) — exact status. */
    @Query("select t from Tenant t where t.id in :ids and t.status = :status and "
            + "(lower(t.name) like :pattern or lower(t.slug) like :pattern "
            + "or lower(t.ownerEmail) like :pattern)")
    Page<Tenant> findByStatusAndSearchPatternInIds(
            @Param("ids") java.util.Collection<String> ids,
            @Param("status") String status, @Param("pattern") String pattern, Pageable pageable);

    /** Directory list restricted to a tenant-id set (planKey filter) — all statuses except one. */
    @Query("select t from Tenant t where t.id in :ids and t.status <> :status and "
            + "(lower(t.name) like :pattern or lower(t.slug) like :pattern "
            + "or lower(t.ownerEmail) like :pattern)")
    Page<Tenant> findByStatusNotAndSearchPatternInIds(
            @Param("ids") java.util.Collection<String> ids,
            @Param("status") String status, @Param("pattern") String pattern, Pageable pageable);

    /** Exact custom-domain lookup for the normalized host (tenant registry adapter). */
    Optional<Tenant> findByCustomDomain(String customDomain);

    /** Billing directory-name search: case-insensitive name contains, excluding one status. */
    Page<Tenant> findByNameContainingIgnoreCaseAndStatusNot(
            String name, String status, Pageable pageable);

    Page<Tenant> findByStatus(String status, Pageable pageable);

    Page<Tenant> findByStatusNot(String status, Pageable pageable);

    /** Custom-domain clash check (case-insensitive, live workspaces only in TS). */
    Optional<Tenant> findFirstByCustomDomainIgnoreCaseAndIdNotAndStatusNot(
            String customDomain, String id, String status);

    boolean existsByCustomDomainIgnoreCaseAndIdNot(String customDomain, String id);

    List<Tenant> findTop6ByStatusNotOrderByCreatedAtDesc(String status);

    long countByStatus(String status);

    long countByStatusNot(String status);

    /** Dashboard "new this month": live tenants created at/after {@code createdAt}. */
    long countByStatusNotAndCreatedAtGreaterThanEqual(String status, Instant createdAt);

    /** Monitoring per-tenant usage rows: live tenants, oldest first (TS order). */
    List<Tenant> findAllByStatusNotOrderByCreatedAtAsc(String status);

    /**
     * Created-at projection for the dashboard growth series: one column over
     * the tenant table instead of loading every Tenant entity into memory.
     */
    @Query("select t.createdAt from Tenant t where t.status <> :status and t.createdAt is not null")
    List<Instant> findCreatedAtByStatusNot(@Param("status") String status);

    /** Per-tenant feature overrides projection (SEC-02); empty when the tenant is unknown. */
    @Query("select t.featureOverrides from Tenant t where t.id = :id")
    Optional<String> findFeatureOverridesById(@Param("id") String id);
}
