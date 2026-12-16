import { describe, expect, test } from "bun:test";
import ExcelJS from "exceljs";

import {
  downloadBlob,
  toCsv,
  toExcelBlob,
  type ExportColumn,
} from "@/lib/export/export-service";
import { parseCSV } from "@/shared/utils/csv";

// Task E12 (brief, ledger P13): client export of already-loaded rows.
// CSV reuses shared/utils/csv.ts (RFC-4180 + formula-injection guard);
// Excel is generated-in-browser via exceljs (dynamic import in the service).

interface Row {
  name: string;
  salary: number;
  note: string | null;
  joined?: Date;
}

const COLUMNS: ExportColumn<Row>[] = [
  { key: "name", label: "Name" },
  { key: "salary", label: "Salary" },
  { key: "note", label: "Note" },
];

const ROWS: Row[] = [
  { name: 'Doe, "JD" J.', salary: 12345, note: "line one\nline two — café ☕" },
  { name: "Anaïs Ñoño", salary: 0, note: null },
  { name: "=1+1+cmd", salary: -50, note: undefined as unknown as string | null },
];

describe("toCsv", () => {
  test("header row comes from column labels", () => {
    const csv = toCsv(ROWS, COLUMNS);
    expect(csv.split("\r\n")[0]).toBe("Name,Salary,Note");
  });

  test("escapes commas, quotes and embedded newlines; unicode passes through", () => {
    const csv = toCsv(ROWS, COLUMNS);
    const parsed = parseCSV(csv);
    expect(parsed[1]).toEqual(['Doe, "JD" J.', "12345", "line one\nline two — café ☕"]);
    expect(parsed[2][0]).toBe("Anaïs Ñoño");
  });

  test("string formula cells are neutralized by the shared escaper; numeric negatives are not", () => {
    const csv = toCsv(ROWS, COLUMNS);
    // The shared csv.ts prefixes string cells starting with = + - @ with '.
    expect(csv).toContain("'=1+1+cmd");
    const parsed = parseCSV(csv);
    // Numbers are emitted verbatim (not string-prefixed).
    expect(parsed[3][1]).toBe("-50");
  });

  test("null/undefined cells become empty fields", () => {
    const parsed = parseCSV(toCsv(ROWS, COLUMNS));
    expect(parsed[2][2]).toBe("");
    expect(parsed[3][2]).toBe("");
  });

  test("format may return a number or a formatted string (commas get quoted)", () => {
    const cols: ExportColumn<Row>[] = [
      { key: "name", label: "Name" },
      { key: "salary", label: "Salary (INR)", format: (v) => `₹${Number(v).toLocaleString("en-IN")}` },
      { key: "salary", label: "Double", format: (v) => Number(v) * 2 },
    ];
    const parsed = parseCSV(toCsv(ROWS, cols));
    expect(parsed[0]).toEqual(["Name", "Salary (INR)", "Double"]);
    expect(parsed[1][1]).toContain("₹");
    expect(parsed[1][2]).toBe("24690");
  });

  test("empty rows -> header-only CSV (single line, no trailing blank row)", () => {
    expect(toCsv([], COLUMNS)).toBe("Name,Salary,Note");
  });

  test("Date values serialize via format or ISO string", () => {
    const cols: ExportColumn<Row>[] = [
      { key: "name", label: "Name" },
      {
        key: "joined",
        label: "Joined",
        format: (v) => (v instanceof Date ? v.toISOString().slice(0, 10) : ""),
      },
    ];
    const parsed = parseCSV(toCsv([{ name: "A", salary: 1, note: null, joined: new Date("2026-01-15T00:00:00Z") }], cols));
    expect(parsed[1]).toEqual(["A", "2026-01-15"]);
  });
});

async function readWorkbook(blob: Blob) {
  const wb = new ExcelJS.Workbook();
  const buffer = Buffer.from(await blob.arrayBuffer()) as unknown as Parameters<
    typeof wb.xlsx.load
  >[0];
  await wb.xlsx.load(buffer);
  return wb;
}

describe("toExcelBlob", () => {
  test("produces a non-empty xlsx blob re-readable by exceljs with header + rows", async () => {
    const blob = await toExcelBlob(ROWS, COLUMNS, "Employees");
    expect(blob.size).toBeGreaterThan(0);
    expect(blob.type).toBe(
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    );
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Employees");
    expect(ws).toBeDefined();
    expect(ws!.rowCount).toBe(1 + ROWS.length);
    expect(ws!.getRow(1).getCell(1).value).toBe("Name");
    expect(ws!.getRow(1).getCell(2).value).toBe("Salary");
    expect(ws!.getRow(2).getCell(1).value).toBe('Doe, "JD" J.');
    expect(ws!.getRow(3).getCell(1).value).toBe("Anaïs Ñoño");
  });

  test("numeric cells (and numeric format results) stay numbers, not strings", async () => {
    const blob = await toExcelBlob(ROWS, COLUMNS, "Nums");
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Nums")!;
    const salary = ws.getRow(2).getCell(2).value;
    expect(salary).toBe(12345);
    expect(typeof salary).toBe("number");
    expect(ws.getRow(3).getCell(2).value).toBe(0);
  });

  test("header row is bold and frozen; AutoFilter covers the header", async () => {
    const blob = await toExcelBlob(ROWS, COLUMNS, "Styled");
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Styled")!;
    expect(ws.getRow(1).getCell(1).font?.bold).toBe(true);
    const view = ws.views?.[0] as { state?: string; ySplit?: number } | undefined;
    expect(view?.state).toBe("frozen");
    expect(view?.ySplit).toBe(1);
    expect(ws.autoFilter).toBeTruthy();
  });

  test("column widths derive from label length and are capped", async () => {
    const longLabel = "A very long column label that exceeds any sane width cap setting";
    const cols: ExportColumn<Row>[] = [
      { key: "name", label: longLabel },
      { key: "salary", label: "Pay" },
    ];
    const blob = await toExcelBlob(ROWS, cols, "Widths");
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Widths")!;
    expect(ws.getColumn(1).width).toBeLessThanOrEqual(50);
    expect(ws.getColumn(2).width ?? 0).toBeGreaterThanOrEqual(10);
  });

  test("empty rows -> header-only but valid workbook", async () => {
    const blob = await toExcelBlob([], COLUMNS, "Empty");
    expect(blob.size).toBeGreaterThan(0);
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Empty")!;
    expect(ws.rowCount).toBe(1);
    expect(ws.getRow(1).getCell(1).value).toBe("Name");
  });

  test("invalid/long sheet names are sanitized to Excel's 31-char rules", async () => {
    const blob = await toExcelBlob(ROWS, COLUMNS, "Bad/Name:With*Invalid?Chars[And]More");
    const wb = await readWorkbook(blob);
    expect(wb.worksheets.length).toBe(1);
    const name = wb.worksheets[0].name;
    expect(name.length).toBeLessThanOrEqual(31);
    expect(name).not.toMatch(/[\\/?*[\]:]/);
    expect(name).toContain("Bad");
  });

  test("string formula cells are stored as inert text, not formulas", async () => {
    const blob = await toExcelBlob(ROWS, COLUMNS, "Safe");
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Safe")!;
    const cell = ws.getRow(4).getCell(1).value;
    // Stored as a plain string starting with the neutralizing apostrophe.
    expect(typeof cell).toBe("string");
    expect(String(cell).startsWith("'=")).toBe(true);
  });

  test("large row set builds in one pass and round-trips the last row", async () => {
    const many: Row[] = Array.from({ length: 2000 }, (_, i) => ({
      name: `Person ${i}`,
      salary: i,
      note: `n${i}`,
    }));
    const blob = await toExcelBlob(many, COLUMNS, "Many");
    const wb = await readWorkbook(blob);
    const ws = wb.getWorksheet("Many")!;
    expect(ws.rowCount).toBe(2001);
    expect(ws.getRow(2001).getCell(1).value).toBe("Person 1999");
    expect(ws.getRow(2001).getCell(2).value).toBe(1999);
  });
});

describe("downloadBlob", () => {
  test("throws a clear error when URL.createObjectURL is unavailable (non-browser / test env without injection)", () => {
    const urlGlobal = URL as unknown as Record<string, unknown>;
    const original = urlGlobal.createObjectURL;
    urlGlobal.createObjectURL = undefined;
    try {
      expect(() => downloadBlob(new Blob(["x"]), "a.csv")).toThrow(
        /downloadBlob requires a browser/,
      );
    } finally {
      urlGlobal.createObjectURL = original;
    }
  });

  test("creates an object URL, clicks a.download, then revokes it", () => {
    const urlGlobal = URL as unknown as Record<string, unknown>;
    const originalCreate = urlGlobal.createObjectURL;
    const originalRevoke = urlGlobal.revokeObjectURL;
    const revoked: string[] = [];
    const captured: { download: string | null; href: string | null } = {
      download: null,
      href: null,
    };
    urlGlobal.createObjectURL = () => "blob:stub-url";
    urlGlobal.revokeObjectURL = (u: string) => {
      revoked.push(u);
    };
    const anchorProto = document.createElement("a").constructor as {
      prototype: { click: () => void };
    };
    const originalClick = anchorProto.prototype.click;
    try {
      anchorProto.prototype.click = function (this: HTMLAnchorElement) {
        captured.download = this.getAttribute("download");
        captured.href = this.getAttribute("href");
      };
      downloadBlob(new Blob(["hello"]), "people.csv");
      expect(captured.download).toBe("people.csv");
      expect(captured.href).toBe("blob:stub-url");
      expect(revoked).toEqual(["blob:stub-url"]);
      // Anchor is removed from the document after the click.
      expect(document.querySelector('a[download="people.csv"]')).toBeNull();
    } finally {
      urlGlobal.createObjectURL = originalCreate;
      urlGlobal.revokeObjectURL = originalRevoke;
      anchorProto.prototype.click = originalClick;
    }
  });
});
