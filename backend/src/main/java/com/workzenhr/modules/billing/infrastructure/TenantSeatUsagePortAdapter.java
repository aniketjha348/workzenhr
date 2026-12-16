package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.application.SeatEnforcementService;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import org.springframework.stereotype.Component;

/**
 * Billing-owned adapter for {@link TenantSeatUsagePort}: delegates to the
 * billing seat-enforcement service so employees (and other business modules)
 * can enforce seat limits through the foundation contract only.
 */
@Component
public class TenantSeatUsagePortAdapter implements TenantSeatUsagePort {

    private final SeatEnforcementService seatEnforcementService;

    public TenantSeatUsagePortAdapter(SeatEnforcementService seatEnforcementService) {
        this.seatEnforcementService = seatEnforcementService;
    }

    @Override
    public void assertSeatAvailableInTx(String tenantId, int needed) {
        seatEnforcementService.assertSeatAvailableInTx(tenantId, needed);
    }
}
