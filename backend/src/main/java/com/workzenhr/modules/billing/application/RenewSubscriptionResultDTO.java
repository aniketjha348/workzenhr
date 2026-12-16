package com.workzenhr.modules.billing.application;

/** Return shape of {@code renewSubscription}: {@code { subscription, payment }}. */
public record RenewSubscriptionResultDTO(SubscriptionDTO subscription, PaymentDTO payment) {
}
