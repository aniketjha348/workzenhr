package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Proves the public-flow RLS binder is a real database backstop, not just a
 * service-level convention: a transaction that starts in platform scope can
 * read both tenants, and after {@link TenantRlsBinder#bindCurrentTransaction}
 * the same transaction sees only the bound tenant and cannot insert a foreign
 * row (SQLSTATE 42501 from the RLS WITH CHECK policy).
 *
 * <p>Opt-in on a disposable PostgreSQL (same env contract as the other DB
 * suites). Rows are rolled back at the end.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class PublicRlsBindingIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String SUFFIX = Long.toString(System.nanoTime(), 36);
    private static final String TENANT_A = "pub-a-" + SUFFIX;
    private static final String TENANT_B = "pub-b-" + SUFFIX;
    private static final String DEPT_A = "pub-dept-a-" + SUFFIX;
    private static final String DEPT_B = "pub-dept-b-" + SUFFIX;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired
    private TenantRlsBinder rlsBinder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void bindingSwitchesAnAlreadyOpenTransactionToTheTenantScope() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        template.executeWithoutResult(status -> {
            EntityManager em = entityManager;
            insertTenant(em, TENANT_A, "pub-a-" + SUFFIX);
            insertTenant(em, TENANT_B, "pub-b-" + SUFFIX);
            insertDepartment(em, DEPT_A, TENANT_A);
            insertDepartment(em, DEPT_B, TENANT_B);

            // Platform scope (transaction began with no session/host tenant).
            assertThat(countDepartments(em)).isEqualTo(2);

            // Public flow resolved tenant A -> every later read is tenant-scoped.
            rlsBinder.bindCurrentTransaction(TENANT_A);
            assertThat(countDepartments(em)).isEqualTo(1);

            // WITH CHECK rejects a foreign-tenant write even though the SQL
            // itself would have been valid in platform scope.
            assertThatThrownBy(() -> insertDepartment(em, "pub-dept-x-" + SUFFIX, TENANT_B))
                    .isInstanceOf(RuntimeException.class);

            status.setRollbackOnly();
        });
    }

    @PersistenceContext
    private EntityManager entityManager;

    private long countDepartments(EntityManager em) {
        Object value = em.createNativeQuery(
                        "select count(*) from department where tenant_id in (:a, :b)")
                .setParameter("a", TENANT_A)
                .setParameter("b", TENANT_B)
                .getSingleResult();
        return ((Number) value).longValue();
    }

    private static void insertTenant(EntityManager em, String id, String slug) {
        em.createNativeQuery("insert into tenant (id, slug, name, owner_email, owner_name, timezone,"
                        + " brand_color, status, allow_cross_year_leave, domain_verified,"
                        + " leave_year_start_month, leave_year_type, created_at, updated_at)"
                        + " values (:id, :slug, 'RLS Tenant', 'rls@example.com', 'RLS Owner',"
                        + " 'Asia/Kolkata', '#000000', 'ACTIVE', false, false, 4, 'CALENDAR', now(), now())")
                .setParameter("id", id)
                .setParameter("slug", slug)
                .executeUpdate();
    }

    private static void insertDepartment(EntityManager em, String id, String tenantId) {
        em.createNativeQuery("insert into department (id, tenant_id, name) values (:id, :tenant, 'RLS Dept')")
                .setParameter("id", id)
                .setParameter("tenant", tenantId)
                .executeUpdate();
    }
}
