package com.workzenhr.modules.billing.application;

import java.time.Instant;

/**
 * Daily billing lifecycle: expire trials, run grace/dunning, keep Starter
 * perpetual, apply scheduled downgrades/cancellations at period end and queue
 * idempotent reminder mail. One call per tenant, safe to replay.
 */
public interface BillingLifecycleService {

    BillingLifecycleSummary runForTenant(String tenantId, Instant now);
}
