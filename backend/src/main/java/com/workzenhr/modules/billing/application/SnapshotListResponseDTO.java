package com.workzenhr.modules.billing.application;

import java.util.List;

/** Snapshot history return shape: {@code { rows }} (latest first, TS caps at 20). */
public record SnapshotListResponseDTO(List<SubscriptionSnapshotDTO> rows) {
}
