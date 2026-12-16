package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;

/**
 * End-contract payload (Wave R4): {@code contractEndDate} optional — null
 * keeps an already-recorded contract end, else falls back to today.
 */
public record ContractorEndRequest(LocalDate contractEndDate) {
}
