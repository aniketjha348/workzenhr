// WorkZen HR — client-side export service (Task E12, ledger P13).
//
// CONTRACT: `rows` MUST be the COMPLETE dataset to export (all pages,
// filters applied) — NOT the currently rendered page slice. Wiring a page
// slice silently exports partial data; server-paginated callers must
// fetch the full filtered set first (or omit CSV/Excel). This service
// never fetches, and there is no server PDF/Excel endpoint and no
// scheduling backend in this plan (P13 ruling). CSV delegates to the shared RFC-4180 util
// (src/shared/utils/csv.ts) — including its spreadsheet formula-injection
// guard — instead of growing a second escaper. Excel is generated in the
// browser via exceljs, loaded with a DYNAMIC import inside toExcelBlob so
// the (heavy) library stays out of the initial bundle until an export is
// actually requested. PDF is deliberately absent here: ExportButton's
// "Print / Save as PDF" path uses the existing .print-root print CSS.

import { toCSV } from "@/shared/utils/csv";

/** One exportable column: reads `row[key]`, optionally reformatted. */
export interface ExportColumn<T> {
  key: Extract<keyof T, string>;
  label: string;
  /**
   * Optional formatter. Receives the raw cell value and the whole row;
   * may return a string, a number (kept numeric in Excel), a boolean, a
   * Date, or null/undefined for an empty cell.
   */
  format?: (
    value: unknown,
    row: T,
  ) => string | number | boolean | Date | null | undefined;
}

/** Formats the ExportButton offers. "pdf" means print/save-as-PDF (P13). */
export type ExportFormat = "csv" | "excel" | "pdf";

/** Downloads a blob under `filename`. Injectable for tests/SSR hosts. */
export type ExportDownloader = (blob: Blob, filename: string) => void;

const XLSX_MIME =
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

type CsvCell = string | number | null;

/** Normalizes a raw/formatted value for the shared CSV escaper. */
function toCsvCell(value: unknown): CsvCell {
  if (value === null || value === undefined) return null;
  if (typeof value === "string" || typeof value === "number") return value;
  if (value instanceof Date) return value.toISOString();
  return String(value);
}

/**
 * Mirrors the formula-injection guard in shared/utils/csv.ts for Excel
 * string cells: untrusted text that Excel would interpret as a formula
 * (leading =, +, -, @, | after optional whitespace, or a leading tab/CR)
 * is stored as inert text behind an apostrophe. Numbers stay numbers.
 */
function guardExcelString(value: string): string {
  if (/^\s*[=+\-@|]/.test(value) || value.startsWith("\t") || value.startsWith("\r")) {
    return `'${value}`;
  }
  return value;
}

/** Normalizes a raw/formatted value for an Excel cell. */
function toExcelCell(value: unknown): string | number | boolean | Date | null {
  if (value === null || value === undefined) return null;
  if (typeof value === "number") {
    // Excel cannot represent NaN/Infinity; emit an explicit empty cell
    // rather than an invalid workbook.
    return Number.isFinite(value) ? value : null;
  }
  if (typeof value === "boolean" || value instanceof Date) return value;
  if (typeof value === "string") return guardExcelString(value);
  return guardExcelString(String(value));
}

function cellValue<T>(row: T, column: ExportColumn<T>): unknown {
  const raw: unknown = row[column.key];
  return column.format ? column.format(raw, row) : raw;
}

/**
 * Serializes rows to a CSV string (CRLF line endings) via the shared
 * `toCSV` util. Cell chunks are collected into arrays and joined once —
 * no quadratic string concatenation on large row sets.
 *
 * `rows` MUST be the complete filtered dataset (all pages) — a rendered
 * page slice silently exports partial data (see file-header contract).
 */
export function toCsv<T>(rows: readonly T[], columns: readonly ExportColumn<T>[]): string {
  const headers = columns.map((column) => column.label);
  const matrix: CsvCell[][] = [];
  for (const row of rows) {
    matrix.push(columns.map((column) => toCsvCell(cellValue(row, column))));
  }
  return toCSV(headers, matrix);
}

/** Excel sheet names: max 31 chars, none of \ / ? * [ ] : */
function sanitizeSheetName(sheetName: string | undefined): string {
  const cleaned = (sheetName ?? "")
    .replace(/[\\/?*[\]:]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 31)
    .trim();
  return cleaned || "Export";
}

/** Column width from label length, floored for readability and capped. */
function columnWidth(label: string): number {
  return Math.min(50, Math.max(10, label.length + 2));
}

/**
 * Builds an .xlsx workbook from rows in a single pass and returns it as a
 * Blob. Header row is bold+frozen with an AutoFilter; widths derive from
 * labels (capped); numeric format results stay numeric cells. Empty row
 * sets still produce a valid header-only workbook.
 *
 * `rows` MUST be the complete filtered dataset (all pages) — a rendered
 * page slice silently exports partial data (see file-header contract).
 */
export async function toExcelBlob<T>(
  rows: readonly T[],
  columns: readonly ExportColumn<T>[],
  sheetName?: string,
): Promise<Blob> {
  const ExcelJS = (await import("exceljs")).default;
  const workbook = new ExcelJS.Workbook();
  workbook.creator = "WorkZen HR";
  const worksheet = workbook.addWorksheet(sanitizeSheetName(sheetName), {
    views: [{ state: "frozen", ySplit: 1 }],
  });

  if (columns.length > 0) {
    worksheet.columns = columns.map((column) => ({
      header: column.label,
      width: columnWidth(column.label),
    }));
    const headerRow = worksheet.getRow(1);
    for (let i = 1; i <= columns.length; i++) {
      const cell = headerRow.getCell(i);
      cell.font = { ...cell.font, bold: true };
    }
    worksheet.autoFilter = {
      from: { row: 1, column: 1 },
      to: { row: 1, column: columns.length },
    };
  }

  for (const row of rows) {
    worksheet.addRow(columns.map((column) => toExcelCell(cellValue(row, column))));
  }

  const buffer = await workbook.xlsx.writeBuffer();
  return new Blob([buffer as unknown as BlobPart], { type: XLSX_MIME });
}

/**
 * Browser download helper: creates an object URL, clicks a temporary
 * `<a download>` anchor, removes it, and revokes the URL.
 *
 * Decision (documented per brief): in non-browser environments (no
 * `document` / `URL.createObjectURL`) this THROWS a clear error rather
 * than silently no-oping, so a misconfigured host fails loudly. Tests
 * and non-browser hosts should inject an `ExportDownloader` instead.
 */
export function downloadBlob(blob: Blob, filename: string): void {
  if (
    typeof document === "undefined" ||
    typeof URL === "undefined" ||
    typeof URL.createObjectURL !== "function"
  ) {
    throw new Error(
      "downloadBlob requires a browser environment with document and URL.createObjectURL; inject a downloader in non-browser/test environments.",
    );
  }
  const url = URL.createObjectURL(blob);
  try {
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = filename;
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
  } finally {
    if (typeof URL.revokeObjectURL === "function") {
      URL.revokeObjectURL(url);
    }
  }
}
