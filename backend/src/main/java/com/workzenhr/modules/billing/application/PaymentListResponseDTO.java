package com.workzenhr.modules.billing.application;

import java.util.List;

/** Payments directory return shape: {@code { rows, total, page, pageSize }}. */
public record PaymentListResponseDTO(List<PaymentDTO> rows, long total, int page, int pageSize) {
}
