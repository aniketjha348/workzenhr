package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Stateless settlement manual-lines CSV import result (Wave V6):
 * {@code {lines, errors, imported}}.
 *
 * <p>{@code lines} are the valid rows as
 * {@link PayrollRunCreateRequest.ManualSettlementLine}s, ready for the
 * frontend to send verbatim in the FINAL_SETTLEMENT create payload's
 * {@code manualSettlementLines}. {@code errors} collects the rejected rows
 * (see {@link SettlementManualLinesImportErrorDTO}); a rejected row never
 * appears in {@code lines}. {@code imported} is always {@code lines.size()}
 * — the compact constructor enforces that invariant so the two can never
 * disagree.
 *
 * <p>Partial-success semantics mirror the employees CSV import: valid rows
 * pass, invalid rows are collected with row numbers, and processing
 * continues after a bad row. Whole-request problems (empty file, header-only
 * file, missing {@code employeeId} column, more than 1000 data rows) are
 * instead rejected with a 400 before any row is examined.
 */
public record SettlementManualLinesImportResponse(
        List<PayrollRunCreateRequest.ManualSettlementLine> lines,
        List<SettlementManualLinesImportErrorDTO> errors,
        int imported) {

    public SettlementManualLinesImportResponse {
        lines = lines == null ? List.of() : List.copyOf(lines);
        errors = errors == null ? List.of() : List.copyOf(errors);
        imported = lines.size();
    }
}
