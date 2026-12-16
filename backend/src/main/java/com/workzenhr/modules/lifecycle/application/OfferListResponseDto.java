package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** Offer register page (newest first, cap 100 like the exit register). */
public record OfferListResponseDto(List<OfferDto> rows) {
}
