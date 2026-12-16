"use client";

// WorkZen HR — ExportButton (Task E12, ledger P13).
//
// Client-side export of the COMPLETE already-loaded dataset (all pages,
// filters applied — never a rendered page slice; see `rows` JSDoc) via a
// dropdown menu:
// CSV (shared RFC-4180 util), Excel (exceljs, dynamically imported by the
// service), and "Print / Save as PDF" — which simply calls window.print()
// so the caller-wrapped `.print-root` content (app/globals.css print
// rules) is what prints; there is no PDF generator and no server export.
// Scheduling is intentionally NOT offered (P13: no scheduler backend and
// no fake UI for it). Errors always surface inline as role="alert".

import * as React from "react";
import { ChevronDown, Download, FileSpreadsheet, FileText, Loader2, Printer } from "lucide-react";

import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import {
  downloadBlob,
  toCsv,
  toExcelBlob,
  type ExportColumn,
  type ExportDownloader,
  type ExportFormat,
} from "@/lib/export/export-service";
import { cn } from "@/shared/utils/cn";

export interface ExportButtonProps<T> {
  /**
   * The COMPLETE dataset to export (all pages, filters applied) — NOT the
   * currently rendered page slice; wiring a page slice silently exports
   * partial data. Server-paginated callers must fetch the full filtered
   * set first (or omit CSV/Excel). This button never fetches.
   */
  rows: readonly T[];
  /**
   * Optional expected total for the complete dataset. Outside production,
   * CSV/Excel export with `rows.length !== expectedTotal` logs a
   * console.warn (likely a partial page slice) but still exports. Print
   * is exempt — printing the visible slice is intentional.
   */
  expectedTotal?: number;
  columns: readonly ExportColumn<T>[];
  /** Base filename; `.csv`/`.xlsx` is applied per format when missing. */
  filename: string;
  /** Formats to offer, in canonical CSV → Excel → Print order. Default all. */
  formats?: readonly ExportFormat[];
  disabled?: boolean;
  /** Trigger label. Default "Export". */
  label?: string;
  /** Excel worksheet name. Defaults to the filename stem (sanitized). */
  sheetName?: string;
  /**
   * Print/PDF handler. Defaults to `window.print()` — wrap the printable
   * content in `.print-root` (existing globals.css print rules) and
   * anything non-printable in `.no-print`.
   */
  onPrintPdf?: () => void;
  /** Download sink. Injectable for tests; defaults to the browser helper. */
  downloader?: ExportDownloader;
  /** Excel builder seam (mostly for tests); defaults to the service. */
  createExcelBlob?: (
    rows: readonly T[],
    columns: readonly ExportColumn<T>[],
    sheetName?: string,
  ) => Promise<Blob>;
  className?: string;
}

const FORMAT_ORDER: readonly ExportFormat[] = ["csv", "excel", "pdf"];

/** "dir/people.csv" -> "people.xlsx"; "people-list" -> "people-list.csv". */
function withExtension(filename: string, extension: string): string {
  const base = filename.split(/[\\/]/).pop()?.trim() || "export";
  const dot = base.lastIndexOf(".");
  const stem = dot > 0 ? base.slice(0, dot) : base;
  return `${stem}.${extension}`;
}

function filenameStem(filename: string): string {
  const base = filename.split(/[\\/]/).pop()?.trim() || "export";
  const dot = base.lastIndexOf(".");
  return dot > 0 ? base.slice(0, dot) : base;
}

function errorMessage(error: unknown): string {
  return error instanceof Error && error.message
    ? error.message
    : "Export failed. Please try again.";
}

export function ExportButton<T>({
  rows,
  expectedTotal,
  columns,
  filename,
  formats = FORMAT_ORDER,
  disabled = false,
  label = "Export",
  sheetName,
  onPrintPdf,
  downloader = downloadBlob,
  createExcelBlob = toExcelBlob,
  className,
}: ExportButtonProps<T>) {
  const [busy, setBusy] = React.useState(false);
  const [error, setError] = React.useState<string | null>(null);

  const activeFormats = FORMAT_ORDER.filter((format) => formats.includes(format));
  const triggerDisabled = disabled || busy || activeFormats.length === 0;

  function assertExportable(): void {
    if (columns.length === 0) {
      throw new Error("Nothing to export: no columns configured.");
    }
  }

  /** Dev-only partial-dataset warning (see `expectedTotal`); never blocks. */
  function warnIfPartial(): void {
    if (expectedTotal === undefined || expectedTotal === rows.length) return;
    if (typeof process !== "undefined" && process.env.NODE_ENV === "production") return;
    console.warn(
      `[ExportButton] rows.length (${rows.length}) !== expectedTotal (${expectedTotal}): export may contain partial data — pass the complete filtered dataset, not a page slice.`,
    );
  }

  function handleCsv(): void {
    setError(null);
    try {
      assertExportable();
      warnIfPartial();
      // UTF-8 BOM so spreadsheet apps open accented text correctly.
      const blob = new Blob(["\uFEFF" + toCsv(rows, columns)], {
        type: "text/csv;charset=utf-8",
      });
      downloader(blob, withExtension(filename, "csv"));
    } catch (caught) {
      setError(errorMessage(caught));
    }
  }

  async function handleExcel(): Promise<void> {
    setError(null);
    setBusy(true);
    try {
      assertExportable();
      warnIfPartial();
      const blob = await createExcelBlob(
        rows,
        columns,
        sheetName ?? filenameStem(filename),
      );
      downloader(blob, withExtension(filename, "xlsx"));
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  function handlePrintPdf(): void {
    setError(null);
    try {
      if (onPrintPdf) {
        onPrintPdf();
      } else if (typeof window === "undefined" || typeof window.print !== "function") {
        throw new Error("Print is only available in the browser.");
      } else {
        window.print();
      }
    } catch (caught) {
      setError(errorMessage(caught));
    }
  }

  return (
    <span className={cn("inline-flex flex-col gap-1", className)}>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button
            type="button"
            variant="outline"
            disabled={triggerDisabled}
            aria-busy={busy || undefined}
          >
            {busy ? (
              <Loader2 className="animate-spin" aria-hidden="true" />
            ) : (
              <Download aria-hidden="true" />
            )}
            {label}
            <ChevronDown aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          {activeFormats.includes("csv") && (
            <DropdownMenuItem disabled={busy} onSelect={handleCsv}>
              <FileText aria-hidden="true" />
              CSV
            </DropdownMenuItem>
          )}
          {activeFormats.includes("excel") && (
            <DropdownMenuItem
              disabled={busy}
              onSelect={() => {
                void handleExcel();
              }}
            >
              <FileSpreadsheet aria-hidden="true" />
              Excel
            </DropdownMenuItem>
          )}
          {activeFormats.includes("pdf") && (
            <DropdownMenuItem disabled={busy} onSelect={handlePrintPdf}>
              <Printer aria-hidden="true" />
              Print / Save as PDF
            </DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
      {error ? (
        <span role="alert" className="text-xs text-destructive">
          {error}
        </span>
      ) : null}
    </span>
  );
}

export type { ExportColumn, ExportFormat };
