package com.workzenhr.platform.tenant;

import com.workzenhr.common.BusinessException;

import java.util.Objects;
import java.util.Optional;

/**
 * Request-scoped holder for the resolved {@link TenantContext}
 * (ThreadLocal, mirroring the legacy request-scoped RLS context store).
 *
 * <p>Lifecycle (enforced by the future request filter/interceptor, not
 * here): {@link #set} once the tenant has been resolved server-side at
 * request entry, {@link #clear} in a {@code finally} block at request end.
 * Code running outside a tenant request (platform scope, schedulers before
 * tenant binding) must call {@link #require()} only when a context is
 * expected; {@link #get()} is the non-throwing probe.
 *
 * <p>Warnings:
 * <ul>
 *   <li>ThreadLocal does <b>not</b> propagate to child threads, async
 *       executors or virtual-thread hops automatically. Background work
 *       must carry the {@link TenantContext} explicitly in its payload,
 *       {@link #set} it before running, and {@link #clear} it afterwards.</li>
 *   <li>Pooled threads (servlet container, connection pools) are reused:
 *       always clear, or the next request inherits a foreign tenant.</li>
 * </ul>
 *
 * <p>TODO (later wave, no DB code this wave): transaction-local RLS
 * propagation — at transaction start, read {@link #get()} and apply it with
 * {@code SET LOCAL app.tenant_id = ...} inside the transaction (never
 * session-level, so pooled connections cannot leak tenant scope), failing
 * closed for tenant-scoped queries when no context is bound. The
 * persistence/infrastructure layer owns that binding.
 */
public final class TenantContextHolder {

    private static final ThreadLocal<TenantContext> CURRENT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    /** Bind {@code context} to the current thread. Null is rejected; use {@link #clear()}. */
    public static void set(TenantContext context) {
        CURRENT.set(Objects.requireNonNull(context, "context must not be null; use clear() to unbind"));
    }

    /** The context bound to the current thread, or empty when unbound. */
    public static Optional<TenantContext> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    /**
     * The context bound to the current thread.
     *
     * @throws BusinessException when no tenant context is bound
     */
    public static TenantContext require() {
        TenantContext context = CURRENT.get();
        if (context == null) {
            throw new BusinessException("No tenant context bound to the current thread");
        }
        return context;
    }

    /** Unbind the current thread's context (call in {@code finally} at request end). */
    public static void clear() {
        CURRENT.remove();
    }
}
