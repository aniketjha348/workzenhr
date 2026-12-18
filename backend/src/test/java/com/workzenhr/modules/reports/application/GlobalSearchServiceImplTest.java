package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * SEC-02: global search section gates. Feature-gated sections (documents,
 * recruitment/jobs) must pass both the session permission and the central
 * module entitlement port (plan + platform feature switch) and fail closed
 * when entitlement is denied or unavailable.
 */
class GlobalSearchServiceImplTest {

    private static final String TENANT = "tenant-9";

    private RecordingJdbcTemplate jdbc;
    private CurrentUserProvider currentUserProvider;
    private TenantApiEntitlementPort entitlementPort;
    private GlobalSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        jdbc = new RecordingJdbcTemplate();
        currentUserProvider = mock(CurrentUserProvider.class);
        entitlementPort = mock(TenantApiEntitlementPort.class);
        service = new GlobalSearchServiceImpl(jdbc, currentUserProvider, entitlementPort);
        SessionContextHolder.set(user(List.of("*")), "sess-1");
        TenantContextHolder.set(new TenantContext(
                TENANT, "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("u1", TENANT, "hr@acme.test", "HR", "OWNER", "ACTIVE", "emp-1",
                false, permissions, SessionScope.TENANT);
    }

    private void grant(List<String> permissions) {
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(user(permissions)));
    }

    private void denyModule(String moduleKey) {
        when(entitlementPort.denialForModule(TENANT, moduleKey))
                .thenReturn(Optional.of(new TenantApiEntitlementPort.Denial(
                        "FEATURE_NOT_ENTITLED", "Module not entitled.")));
    }

    private boolean queried(String tableFragment) {
        return jdbc.queries.stream().anyMatch(sql -> sql.contains(tableFragment));
    }

    @Test
    void shortQuerySkipsAllSectionsAndEntitlementChecks() {
        grant(List.of("*"));

        GlobalSearchResultDto result = service.search("a");

        assertThat(result.employees()).isEmpty();
        assertThat(result.announcements()).isEmpty();
        assertThat(result.documents()).isEmpty();
        assertThat(result.jobs()).isEmpty();
        assertThat(jdbc.queries).isEmpty();
        verifyNoInteractions(entitlementPort);
    }

    @Test
    void returnsAllSectionsWhenPermissionsAndModulesAreEntitled() {
        grant(List.of("*"));

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.employees()).hasSize(1);
        assertThat(result.announcements()).hasSize(1);
        assertThat(result.documents()).hasSize(1);
        assertThat(result.jobs()).hasSize(1);
        assertThat(queried("from employee e")).isTrue();
        assertThat(queried("from announcements")).isTrue();
        assertThat(queried("from document_file")).isTrue();
        assertThat(queried("from job_opening")).isTrue();
        verify(entitlementPort).denialForModule(TENANT, "documents");
        verify(entitlementPort).denialForModule(TENANT, "recruitment");
    }

    @Test
    void deniesOnlyDocumentsSectionWhenDocumentsModuleIsNotEntitled() {
        grant(List.of("*"));
        denyModule("documents");

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.documents()).isEmpty();
        assertThat(result.jobs()).hasSize(1);
        assertThat(queried("from document_file")).isFalse();
        assertThat(queried("from job_opening")).isTrue();
    }

    @Test
    void deniesOnlyJobsSectionWhenRecruitmentModuleIsNotEntitled() {
        grant(List.of("*"));
        denyModule("recruitment");

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.jobs()).isEmpty();
        assertThat(result.documents()).hasSize(1);
        assertThat(queried("from job_opening")).isFalse();
        assertThat(queried("from document_file")).isTrue();
    }

    @Test
    void entitlementCheckFailureFailsClosedForAffectedSectionOnly() {
        grant(List.of("*"));
        when(entitlementPort.denialForModule(TENANT, "documents"))
                .thenThrow(new IllegalStateException("settings store unavailable"));

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.documents()).isEmpty();
        assertThat(result.jobs()).hasSize(1);
        assertThat(result.employees()).hasSize(1);
        assertThat(result.announcements()).hasSize(1);
        assertThat(queried("from document_file")).isFalse();
        assertThat(queried("from job_opening")).isTrue();
    }

    @Test
    void keepsPermissionGatesAlongsideModuleEntitlements() {
        grant(List.of("employees:read", "documents:read_all"));

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.employees()).hasSize(1);
        assertThat(result.documents()).hasSize(1);
        assertThat(result.announcements()).isEmpty();
        assertThat(result.jobs()).isEmpty();
        assertThat(queried("from announcements")).isFalse();
        assertThat(queried("from job_opening")).isFalse();
        verify(entitlementPort, never()).denialForModule(TENANT, "recruitment");
    }

    @Test
    void missingPermissionsDoNotQueryAnySectionOrEntitlement() {
        grant(List.of());

        GlobalSearchResultDto result = service.search("acme");

        assertThat(result.employees()).isEmpty();
        assertThat(result.announcements()).isEmpty();
        assertThat(result.documents()).isEmpty();
        assertThat(result.jobs()).isEmpty();
        assertThat(jdbc.queries).isEmpty();
        verifyNoInteractions(entitlementPort);
    }

    @Test
    void legacyConstructorWithoutEntitlementPortFailsClosedForFeatureGatedSections() {
        GlobalSearchServiceImpl legacy = new GlobalSearchServiceImpl(jdbc, currentUserProvider);
        grant(List.of("*"));

        GlobalSearchResultDto result = legacy.search("acme");

        assertThat(result.employees()).hasSize(1);
        assertThat(result.announcements()).hasSize(1);
        assertThat(result.documents()).isEmpty();
        assertThat(result.jobs()).isEmpty();
        assertThat(queried("from document_file")).isFalse();
        assertThat(queried("from job_opening")).isFalse();
    }

    private static final class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<String> queries = new ArrayList<>();

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            queries.add(sql);
            try {
                ResultSet rs = mock(ResultSet.class);
                when(rs.getString(anyInt())).thenReturn("row-1");
                return List.of(rowMapper.mapRow(rs, 0));
            } catch (SQLException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }
}
