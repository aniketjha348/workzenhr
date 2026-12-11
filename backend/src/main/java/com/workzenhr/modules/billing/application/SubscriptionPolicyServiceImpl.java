package com.workzenhr.modules.billing.application;

import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Pure subscription access/seat-limit policy — port of TS
 * {@code calculators/subscription-policy.ts}. Stateless: no DB access.
 *
 * <p>Grace window {@code SUBSCRIPTION_GRACE_DAYS = 7}: access stays valid
 * until {@code currentPeriodEnd + 7 days}. No period data fails open,
 * exactly like TS, so a workspace is never locked out by missing data.
 */
@Service
public class SubscriptionPolicyServiceImpl implements SubscriptionPolicyService {

    /** TS {@code SUBSCRIPTION_GRACE_DAYS}. */
    static final int SUBSCRIPTION_GRACE_DAYS = 7;

    @Override
    public SubscriptionAccessDTO subscriptionAccess(SubscriptionAccessInputDTO input) {
        if (input == null) {
            // TS receives an object; a missing input carries no period data,
            // so the fail-open branch applies.
            return SubscriptionAccessDTO.validAccess();
        }
        if ("CANCELLED".equals(input.status())) {
            Instant endedAt = input.cancelledAt() != null ? input.cancelledAt() : input.currentPeriodEnd();
            return SubscriptionAccessDTO.invalidAccess("CANCELLED", endedAt);
        }
        if ("EXPIRED".equals(input.status())) {
            return SubscriptionAccessDTO.invalidAccess("EXPIRED", input.currentPeriodEnd());
        }
        // No period data: fail open rather than locking a workspace by accident.
        if (input.currentPeriodEnd() == null) {
            return SubscriptionAccessDTO.validAccess();
        }
        Instant now = input.now() != null ? input.now() : Instant.now();
        Instant graceEnd = input.currentPeriodEnd().plus(Duration.ofDays(SUBSCRIPTION_GRACE_DAYS));
        if (now.isAfter(graceEnd)) {
            return SubscriptionAccessDTO.invalidAccess("PERIOD_ENDED", input.currentPeriodEnd());
        }
        return SubscriptionAccessDTO.validAccess();
    }

    @Override
    public Integer effectiveSeatLimit(EffectiveSeatLimitInputDTO input) {
        if (input == null) {
            return null;
        }
        int seats = input.seats() != null ? input.seats() : 0;
        int cap = input.snapshotMaxSeats() != null
                ? input.snapshotMaxSeats()
                : (input.planMaxEmployees() != null ? input.planMaxEmployees() : 0);
        if (seats > 0) {
            // TS truthiness: a snapshot cap of 0 is falsy and does not bound.
            if (input.snapshotMaxSeats() != null && input.snapshotMaxSeats() != 0) {
                return Math.min(seats, input.snapshotMaxSeats());
            }
            return seats;
        }
        return cap > 0 ? cap : null;
    }
}
