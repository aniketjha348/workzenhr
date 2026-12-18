package com.workzenhr.modules.reports.application;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implementation of {@link GlobalSearchService} — port of the TS inline
 * {@code /search} route logic: fewer than two characters returns everything
 * empty, each section is capped at its TS take limit
 * (employees 6, announcements 5, documents 4, jobs 4), and every section is a
 * tenant-scoped read projection (search owns no data and may not import the
 * owning modules' classes).
 *
 * <p>Gates (Wave X + SEC-02): every section requires its session permission
 * ({@code employees:read}, {@code announcements:read},
 * {@code documents:read_all}, {@code recruitment:read}). The documents and
 * jobs sections additionally require their feature-gated catalog modules
 * ({@code documents}, {@code recruitment}) to be entitled for the tenant's
 * plan and enabled by the platform feature switches, resolved through
 * {@link TenantApiEntitlementPort#denialForModule(String, String)}. A denial,
 * unavailable entitlement check, or null port fails the section closed
 * (empty). The TS department/tier visibility rules for announcements and
 * documents remain a documented cross-module follow-up (audience/tier columns
 * are not modelled in the read projection yet) and are NOT faked.
 */
@Service
@Transactional(readOnly = true)
public class GlobalSearchServiceImpl implements GlobalSearchService {

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUserProvider; // may be null via legacy ctor
    private final TenantApiEntitlementPort tenantApiEntitlementPort; // may be null via legacy ctor

    public GlobalSearchServiceImpl(JdbcTemplate jdbc) {
        this(jdbc, null, null);
    }

    public GlobalSearchServiceImpl(JdbcTemplate jdbc, CurrentUserProvider currentUserProvider) {
        this(jdbc, currentUserProvider, null);
    }

    @Autowired
    public GlobalSearchServiceImpl(JdbcTemplate jdbc,
                                   CurrentUserProvider currentUserProvider,
                                   TenantApiEntitlementPort tenantApiEntitlementPort) {
        this.jdbc = jdbc;
        this.currentUserProvider = currentUserProvider;
        this.tenantApiEntitlementPort = tenantApiEntitlementPort;
    }

    @Override
    public GlobalSearchResultDto search(String q) {
        String term = q == null ? "" : q.trim();
        if (term.length() < 2) {
            return new GlobalSearchResultDto(List.of(), List.of(), List.of(), List.of());
        }
        String tenantId = ReportTenant.tenantId();
        String like = "%" + term.toLowerCase() + "%";
        List<String> permissions = currentPermissions();
        boolean canReadEmployees = hasPermission(permissions, "employees:read");
        boolean canReadJobs = hasPermission(permissions, "recruitment:read")
                && isModuleEntitled(tenantId, "recruitment");
        boolean canReadAnnouncements = hasPermission(permissions, "announcements:read");
        boolean canReadDocuments = hasPermission(permissions, "documents:read_all")
                && isModuleEntitled(tenantId, "documents");

        List<SearchEmployeeDto> employees = canReadEmployees ? jdbc.query("""
                select e.id, e.first_name, e.last_name, e.employee_code, d.title
                  from employee e
                  left join designation d on d.id = e.designation_id and d.tenant_id = e.tenant_id
                 where e.tenant_id = ? and e.deleted_at is null
                   and (lower(e.first_name || ' ' || e.last_name) like ?
                        or lower(e.employee_code) like ? or lower(coalesce(e.email, '')) like ?)
                 order by e.first_name
                 limit 6""",
                (rs, i) -> new SearchEmployeeDto(
                        rs.getString(1),
                        ((rs.getString(2) == null ? "" : rs.getString(2)) + " "
                                + (rs.getString(3) == null ? "" : rs.getString(3))).trim(),
                        rs.getString(4), rs.getString(5)),
                tenantId, like, like, like) : List.of();

        List<SearchAnnouncementDto> announcements = canReadAnnouncements ? jdbc.query("""
                select id, title, priority from announcements
                 where tenant_id = ? and lower(title) like ?
                 order by created_at desc
                 limit 5""",
                (rs, i) -> new SearchAnnouncementDto(rs.getString(1), rs.getString(2), rs.getString(3)),
                tenantId, like) : List.of();

        List<SearchDocumentDto> documents = canReadDocuments ? jdbc.query("""
                select id, name, category from document_file
                 where tenant_id = ? and deleted_at is null and lower(name) like ?
                 order by created_at desc
                 limit 4""",
                (rs, i) -> new SearchDocumentDto(rs.getString(1), rs.getString(2), rs.getString(3)),
                tenantId, like) : List.of();

        List<SearchJobDto> jobs = canReadJobs ? jdbc.query("""
                select id, title, status from job_opening
                 where tenant_id = ? and lower(title) like ?
                 order by created_at desc
                 limit 4""",
                (rs, i) -> new SearchJobDto(rs.getString(1), rs.getString(2), rs.getString(3)),
                tenantId, like) : List.of();

        return new GlobalSearchResultDto(employees, announcements, documents, jobs);
    }

    private boolean isModuleEntitled(String tenantId, String moduleKey) {
        if (tenantApiEntitlementPort == null) {
            return false;
        }
        try {
            return tenantApiEntitlementPort.denialForModule(tenantId, moduleKey).isEmpty();
        } catch (RuntimeException ex) {
            // Never expose a feature-gated section when its entitlement
            // cannot be verified.
            return false;
        }
    }

    private List<String> currentPermissions() {
        if (currentUserProvider == null) {
            return List.of();
        }
        try {
            return currentUserProvider.currentTenantUser()
                    .map(CurrentUser::permissions)
                    .filter(java.util.Objects::nonNull)
                    .map(List::copyOf)
                    .orElseGet(List::of);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    private static boolean hasPermission(List<String> permissions, String permission) {
        return permissions != null
                && (permissions.contains("*") || permissions.contains(permission));
    }
}
