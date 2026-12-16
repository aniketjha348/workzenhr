package com.workzenhr.modules.billing.application;

import java.util.List;

/** Subscription directory return shape: {@code { rows, total, page, pageSize }}. */
public record SubscriptionListResponseDTO(List<SubscriptionDTO> rows, long total, int page, int pageSize) {
}
