package com.workzenhr.modules.auth.infrastructure;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Binds an already-open transaction to a server-resolved tenant for Row Level
 * Security, after the transaction has started.
 *
 * <p>{@link TenantScopedTransactionManager} binds the tenant at transaction
 * begin from the session/host context. Public endpoints (careers, contractor
 * portal, offers, preboarding) are different: they start unauthenticated and
 * resolve their tenant <em>inside</em> the request from a slug or credential,
 * so the transaction begins in platform scope ({@code BYPASSRLS}). Once the
 * credential is resolved, the owning service calls
 * {@link #bindCurrentTransaction(String)} before touching tenant data; from
 * that point the transaction runs as {@code workzenhr_app} with
 * {@code app.tenant_id} set, and PostgreSQL RLS enforces the tenant boundary
 * as a second line of defence behind the explicit tenant filters.
 *
 * <p>Uses {@code SET LOCAL} / {@code set_config(..., true)}: the binding dies
 * with the transaction and can never leak through a pooled connection.
 *
 * <p>What must stay before the bind call: resolving the credential itself
 * (tenant registry / portal token hash lookup), because those lookups are
 * intentionally cross-tenant. Everything after it (job openings, contractor
 * rows, payslips, session inserts) is tenant-scoped.
 */
@Component
public class TenantRlsBinder {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Switch the current transaction to {@code workzenhr_app} scoped to
     * {@code tenantId}.
     *
     * @throws IllegalArgumentException when the tenant id is blank
     * @throws IllegalStateException    when there is no active transaction
     *                                  (the caller forgot {@code @Transactional},
     *                                  so the binding would not be atomic)
     */
    public void bindCurrentTransaction(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId is required to bind RLS");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Tenant RLS binding requires an active transaction; annotate the caller with @Transactional");
        }
        // Role name is a compile-time constant, never request data.
        entityManager.createNativeQuery(
                        "SET LOCAL ROLE " + TenantScopedTransactionManager.APP_ROLE)
                .executeUpdate();
        entityManager.createNativeQuery("SELECT set_config('app.tenant_id', :tenantId, true)")
                .setParameter("tenantId", tenantId)
                .getSingleResult();
        entityManager.createNativeQuery("SELECT set_config('app.scope', :scope, true)")
                .setParameter("scope", TenantScopedTransactionManager.SCOPE_TENANT)
                .getSingleResult();
    }
}
