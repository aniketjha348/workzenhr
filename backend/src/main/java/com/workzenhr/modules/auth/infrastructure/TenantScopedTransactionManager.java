package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.MachineTenantContextHolder;
import com.workzenhr.platform.tenant.HttpRequestScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TrustedUnscopedRequest;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Transaction manager that binds the server-derived tenant scope into the
 * PostgreSQL transaction before any application SQL runs (master prompt
 * §5.1/§5.2, DATABASE_DESIGN §5; migration {@code V2__tenant_rls.sql}).
 *
 * <p>At {@code doBegin} it resolves the binding from server-side state only —
 * the authenticated session first ({@link SessionContextHolder}), then the
 * host-resolved {@link TenantContextHolder} — and applies it transaction-locally:
 * <ul>
 *   <li>TENANT scope: {@code SET LOCAL ROLE workzenhr_app} plus
 *       {@code set_config('app.tenant_id', <tenant>, true)}. From then on the
 *       tenant RLS policies (FORCE) decide visibility: rows of other tenants
 *       are invisible and unwritable at the database itself.</li>
 *   <li>PLATFORM scope (and unbound trusted work such as schedulers):
 *       {@code SET LOCAL ROLE workzenhr_platform} +
 *       {@code set_config('app.scope', 'platform', true)}; that role carries
 *       BYPASSRLS for operator/registry reads.</li>
 * </ul>
 *
 * <p>Everything is {@code SET LOCAL} / {@code set_config(..., true)}: the
 * binding dies with the transaction, so pooled connections can never leak a
 * tenant into the next request. Client-supplied headers play no part — the
 * session and the host-derived context are both server-resolved upstream
 * ({@code TenantResolutionFilter} → {@code AuthSessionFilter} →
 * {@code ServerIdentityBoundaryFilter}).
 *
 * <p>Fail-closed behaviour: a TENANT session without a tenant id is a broken
 * invariant and aborts the transaction instead of silently running unscoped.
 * A tenant binding with an empty tenant is impossible by construction.
 */
public class TenantScopedTransactionManager extends JpaTransactionManager {

    public static final String APP_ROLE = "workzenhr_app";
    public static final String PLATFORM_ROLE = "workzenhr_platform";
    public static final String SCOPE_TENANT = "tenant";
    public static final String SCOPE_PLATFORM = "platform";

    /**
     * The resolved database binding for the current thread.
     *
     * @param scope     {@code tenant} or {@code platform}
     * @param tenantId  server-derived tenant id for tenant scope, {@code null} for platform
     * @param roleName  PostgreSQL role to assume transaction-locally, or {@code null}
     *                  to keep the connection role (platform scope: the owner role,
     *                  which carries BYPASSRLS; {@code workzenhr_platform} cannot
     *                  get BYPASSRLS on managed PostgreSQL)
     */
    public record Binding(String scope, String tenantId, String roleName) {
    }

    public TenantScopedTransactionManager() {
        super();
    }

    public TenantScopedTransactionManager(jakarta.persistence.EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    /**
     * Resolves the binding for the current thread from server-side state.
     * Session wins over the host context (the boundary filter has already
     * verified they agree on tenant routes).
     *
     * @throws IllegalStateException when a TENANT session carries no tenant id
     */
    public static Binding resolveBinding() {
        // Machine-authenticated requests (Wave BF connector ingestion) carry
        // a token-derived tenant in MachineTenantContextHolder — set ONLY by
        // ConnectorAuthFilter after verifying the connector credential against
        // the database. This check must come first: machine requests have no
        // user session and no host tenant context, so without it they would
        // fall through to the platform BYPASSRLS binding and see every
        // tenant's rows. A machine binding with a blank tenant is a broken
        // invariant and fails closed.
        Optional<String> machineTenant = MachineTenantContextHolder.tenantId();
        if (machineTenant.isPresent()) {
            String tenantId = machineTenant.get();
            if (tenantId.isBlank()) {
                throw new IllegalStateException(
                        "Machine context without a tenant id cannot be bound to a transaction");
            }
            return new Binding(SCOPE_TENANT, tenantId, APP_ROLE);
        }
        Optional<CurrentUser> session = SessionContextHolder.currentUser();    if (session.isPresent()) {
            CurrentUser user = session.get();
            if (user.scope() == SessionScope.PLATFORM) {
                return platformBinding();
            }
            String tenantId = user.tenantId();
            if (tenantId == null || tenantId.isBlank()) {
                throw new IllegalStateException(
                        "TENANT session without a tenant id cannot be bound to a transaction");
            }
            return new Binding(SCOPE_TENANT, tenantId, APP_ROLE);
        }
        Optional<TenantContext> hostTenant = TenantContextHolder.get();
        if (hostTenant.isPresent()) {
            String tenantId = hostTenant.get().tenantId();
            if (tenantId != null && !tenantId.isBlank()) {
                return new Binding(SCOPE_TENANT, tenantId, APP_ROLE);
            }
        }
        // Fail closed on HTTP request threads: a request with no session, no
        // host tenant and no machine tenant must not silently borrow the
        // platform BYPASSRLS binding. Only the auth/public routes that bind
        // RLS inside the request (after resolving a credential) are exempt.
        // Non-request work (schedulers, workers, tests) keeps the platform
        // binding by design.
        if (HttpRequestScope.isActive() && !TrustedUnscopedRequest.isActive()) {
            throw new IllegalStateException(
                    "Unscoped HTTP transaction: no session, host tenant or machine tenant is bound");
        }
        return platformBinding();
    }

    private static Binding platformBinding() {
        // No SET ROLE: platform scope runs as the connection role (owner,
        // BYPASSRLS). workzenhr_platform is RLS-bound on tenant tables and
        // cannot be given BYPASSRLS on managed PostgreSQL (Neon), which broke
        // platform session issuance and the retention jobs.
        return new Binding(SCOPE_PLATFORM, null, null);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        // Resolve the binding BEFORE opening the transaction/borrowing the
        // connection: a fail-closed resolution error must not leave an opened
        // transaction (and its locks) behind on a pooled connection.
        Binding binding = resolveBinding();
        super.doBegin(transaction, definition);
        EntityManager entityManager = currentEntityManager();
        try {
            if (binding.roleName() != null) {
                entityManager.createNativeQuery("SET LOCAL ROLE " + binding.roleName()).executeUpdate();
            }
            if (SCOPE_TENANT.equals(binding.scope())) {
                entityManager.createNativeQuery("SELECT set_config('app.tenant_id', :tenantId, true)")
                        .setParameter("tenantId", binding.tenantId())
                        .getSingleResult();
                entityManager.createNativeQuery("SELECT set_config('app.scope', 'tenant', true)")
                        .getSingleResult();
            } else {
                entityManager.createNativeQuery("SELECT set_config('app.scope', 'platform', true)")
                        .getSingleResult();
            }
        } catch (RuntimeException ex) {
            throw new TransactionSystemException(
                    "Failed to bind tenant scope to the database transaction", ex);
        }
    }

    private EntityManager currentEntityManager() {
        Object resource = TransactionSynchronizationManager.getResource(getEntityManagerFactory());
        if (resource instanceof EntityManagerHolder holder) {
            return holder.getEntityManager();
        }
        throw new TransactionSystemException(
                "No EntityManager bound to the current transaction; cannot apply tenant scope");
    }
}
