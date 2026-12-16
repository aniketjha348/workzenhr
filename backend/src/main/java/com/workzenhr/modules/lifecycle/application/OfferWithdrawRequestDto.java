package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Size;

/** Withdraw a DRAFT/SENT offer (recorded as the response note). */
public record OfferWithdrawRequestDto(@Size(max = 1000) String reason) {
}
