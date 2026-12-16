package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Stateless CSV -> {@code ManualSettlementLine} transform for the
 * FINAL_SETTLEMENT manual-lines import (Wave V6). Nothing is persisted:
 * the returned lines are meant to be sent verbatim by the frontend in the
 * {@code manualSettlementLines} field of the payroll-run create payload,
 * where {@code PayrollRunServiceImpl} applies its existing validation and
 * merge semantics. This parser only guarantees the same syntactic rules
 * that create validation enforces (non-blank employee, no duplicates,
 * every supplied amount {@code >= 0}) so a clean import result replays
 * through create without a surprise 400.
 *
 * <p>CSV contract (mirrors the employees import precedent in
 * {@code EmployeeImportExportServiceImpl}):
 * <ul>
 *   <li>Header row required, names case-insensitive, order-free. Columns:
 *       {@code employeeId} (required) plus the optional amounts
 *       {@code noticePay}, {@code gratuity}, {@code reimbursement},
 *       {@code advances}, {@code otherCredits}, {@code recoveries},
 *       {@code statutoryDeductions}. Unknown columns are ignored; a
 *       repeated header keeps its first occurrence.</li>
 *   <li>Basic RFC-4180 quoting (quoted fields may carry commas, escaped
 *       {@code ""} quotes and embedded newlines; CRLF/LF/CR line endings
 *       all count). {@code api.PayrollCsv} is writer-only, so the reader
 *       here is a minimal parser modelled on the employees {@code parseCsv}.
 *       Numbers are plain decimals: thousand separators are <em>not</em>
 *       grouped, so a quoted {@code "1,000"} is a non-numeric field error,
 *       not 1000.</li>
 *   <li>Blank cells (and absent optional columns) read as {@code null}
 *       ("not supplied"). At most {@value #MAX_DATA_ROWS} data rows.</li>
 *   <li>Whole-request failures throw 400 {@code VALIDATION_FAILED} and
 *       return nothing: empty/blank body, header-only file (no data rows),
 *       missing {@code employeeId} column, or more than
 *       {@value #MAX_DATA_ROWS} data rows. (Header-only is a 400, not an
 *       empty 200, following the employees import's "no data rows"
 *       refusal.)</li>
 *   <li>Per-row failures are collected in {@code errors} (row = logical
 *       CSV row, header is row 1) and the row is dropped; valid rows still
 *       pass. A row may contribute several errors (one per bad field).
 *       All-blank rows ({@code ",,"}) are skipped silently and do not
 *       renumber the following rows. Duplicate {@code employeeId} is
 *       judged against earlier <em>accepted</em> rows: the first accepted
 *       row is kept and each later duplicate is a row error, while a
 *       rejected first attempt does not block a later clean row for the
 *       same employee.</li>
 * </ul>
 */
@Component
public class SettlementManualLinesCsvParser {

    /** Maximum number of data rows accepted per import (header excluded). */
    static final int MAX_DATA_ROWS = 1000;

    /** Canonical amount column names, in {@code ManualSettlementLine} order. */
    private static final List<String> AMOUNT_FIELDS = List.of(
            "noticePay", "gratuity", "reimbursement", "advances",
            "otherCredits", "recoveries", "statutoryDeductions");

    private static final String EMPLOYEE_ID_FIELD = "employeeId";

    /**
     * Parses {@code csvText} into the partial-success import result.
     *
     * @throws BusinessException 400 for whole-request problems (see class notes)
     */
    public SettlementManualLinesImportResponse parse(String csvText) {
        List<List<String>> rows = parseCsv(csvText);
        if (rows.isEmpty()) {
            throw invalid("The CSV file is empty.");
        }

        List<String> header = new ArrayList<>();
        for (String h : rows.get(0)) {
            header.add(h == null ? "" : h.trim().toLowerCase(Locale.ROOT));
        }
        int employeeIdIdx = header.indexOf("employeeId".toLowerCase(Locale.ROOT));
        if (employeeIdIdx < 0) {
            throw invalid("Missing required column(s): employeeId.");
        }
        List<Integer> amountIndexes = new ArrayList<>(AMOUNT_FIELDS.size());
        for (String field : AMOUNT_FIELDS) {
            amountIndexes.add(header.indexOf(field.toLowerCase(Locale.ROOT)));
        }

        List<List<String>> dataRows = rows.subList(1, rows.size());
        long nonBlankRows = dataRows.stream().filter(row -> !isAllBlank(row)).count();
        if (nonBlankRows == 0) {
            throw invalid("The CSV file has no data rows.");
        }
        if (nonBlankRows > MAX_DATA_ROWS) {
            throw invalid("Imports are limited to " + MAX_DATA_ROWS + " rows per file.");
        }

        List<PayrollRunCreateRequest.ManualSettlementLine> lines = new ArrayList<>();
        List<SettlementManualLinesImportErrorDTO> errors = new ArrayList<>();
        Set<String> acceptedEmployeeIds = new HashSet<>();

        for (int i = 0; i < dataRows.size(); i++) {
            int rowNum = i + 2; // header is row 1
            List<String> row = dataRows.get(i);
            if (isAllBlank(row)) {
                continue;
            }

            List<SettlementManualLinesImportErrorDTO> rowErrors = new ArrayList<>();
            String employeeId = cell(row, employeeIdIdx);
            if (employeeId.isEmpty()) {
                rowErrors.add(new SettlementManualLinesImportErrorDTO(
                        rowNum, EMPLOYEE_ID_FIELD, "Missing employeeId."));
            }

            BigDecimal[] amounts = new BigDecimal[AMOUNT_FIELDS.size()];
            for (int f = 0; f < AMOUNT_FIELDS.size(); f++) {
                String field = AMOUNT_FIELDS.get(f);
                String text = cell(row, amountIndexes.get(f));
                if (text.isEmpty()) {
                    amounts[f] = null;
                    continue;
                }
                try {
                    BigDecimal value = new BigDecimal(text);
                    if (value.signum() < 0) {
                        rowErrors.add(new SettlementManualLinesImportErrorDTO(
                                rowNum, field, "'" + field + "' must be >= 0."));
                    } else {
                        amounts[f] = value;
                    }
                } catch (NumberFormatException ex) {
                    rowErrors.add(new SettlementManualLinesImportErrorDTO(rowNum, field,
                            "Invalid numeric value \"" + text + "\" for '" + field
                                    + "' (expected a plain decimal >= 0)."));
                }
            }

            if (!rowErrors.isEmpty()) {
                errors.addAll(rowErrors);
                continue;
            }
            if (!acceptedEmployeeIds.add(employeeId)) {
                errors.add(new SettlementManualLinesImportErrorDTO(rowNum, EMPLOYEE_ID_FIELD,
                        "Duplicate employeeId \"" + employeeId + "\" (keeping the first row)."));
                continue;
            }
            lines.add(new PayrollRunCreateRequest.ManualSettlementLine(
                    employeeId,
                    amounts[0], amounts[1], amounts[2], amounts[3],
                    amounts[4], amounts[5], amounts[6]));
        }

        return new SettlementManualLinesImportResponse(lines, errors, lines.size());
    }

    private static boolean isAllBlank(List<String> row) {
        for (String cell : row) {
            if (cell != null && !cell.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    // ---- CSV reader (modelled on the employees import parseCsv) ----

    /**
     * Minimal RFC-4180 reader: quoted fields with embedded commas/newlines
     * and {@code ""} escapes; CRLF, LF and CR line endings; a leading BOM
     * is stripped; empty (single-blank-cell) rows are skipped, as in the
     * employees import, so row numbers count logical kept rows.
     */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        if (text == null) {
            return rows;
        }
        String src = text.startsWith("\uFEFF") ? text.substring(1) : text;
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < src.length(); i++) {
            char ch = src.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < src.length() && src.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < src.length() && src.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString());
                field.setLength(0);
                if (row.size() > 1 || !row.get(0).isEmpty()) {
                    rows.add(new ArrayList<>(row));
                }
                row = new ArrayList<>();
            } else {
                field.append(ch);
            }
        }
        row.add(field.toString());
        if (row.size() > 1 || !row.get(0).isEmpty()) {
            rows.add(new ArrayList<>(row));
        }
        return rows;
    }

    private static String cell(List<String> row, int idx) {
        if (idx < 0 || idx >= row.size() || row.get(idx) == null) {
            return "";
        }
        return row.get(idx).trim();
    }
}
