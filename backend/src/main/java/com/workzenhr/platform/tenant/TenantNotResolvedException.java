package com.workzenhr.platform.tenant;

import com.workzenhr.common.BusinessException;

/**
 * Thrown when a request host cannot be resolved to a tenant: malformed
 * host, unknown host, or the platform-admin host (never a tenant host).
 * Fail-closed per master prompt §5.1 ("reject unknown or malformed hosts").
 *
 * <p>Extends the shared-kernel {@link BusinessException} using only its
 * existing message constructor.
 */
public class TenantNotResolvedException extends BusinessException {

    public TenantNotResolvedException(String message) {
        super(message);
    }
}
