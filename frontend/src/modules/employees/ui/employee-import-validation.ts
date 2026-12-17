// Client-side pre-flight checks for the employee CSV importer. The backend
// remains authoritative (size, headers, 500-row cap, per-row validation); these
// helpers only stop obvious mistakes before a file is uploaded.

export const MAX_IMPORT_BYTES = 2 * 1024 * 1024;
export const MAX_IMPORT_ROWS = 500;
export const REQUIRED_IMPORT_HEADERS = ["firstName", "lastName", "joiningDate"] as const;
export const OPTIONAL_IMPORT_HEADERS = [
  "email",
  "phone",
  "department",
  "designation",
  "employmentType",
] as const;
export const IMPORT_HEADERS = [...REQUIRED_IMPORT_HEADERS, ...OPTIONAL_IMPORT_HEADERS];

export interface EmployeeCsvCheck {
  missingRequired: string[];
  missingOptional: string[];
  rowCount: number;
  rowLimitExceeded: boolean;
  hasHeaderRow: boolean;
}

/** Split a CSV payload into logical records (quoted newlines stay inside one record). */
function splitRecords(text: string): string[] {
  const records: string[] = [];
  let current = "";
  let inQuotes = false;
  for (let i = 0; i < text.length; i += 1) {
    const ch = text[i];
    if (inQuotes) {
      current += ch;
      if (ch === '"') {
        if (text[i + 1] === '"') {
          current += '"';
          i += 1;
        } else {
          inQuotes = false;
        }
      }
      continue;
    }
    if (ch === '"') {
      inQuotes = true;
      current += ch;
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && text[i + 1] === "\n") i += 1;
      records.push(current);
      current = "";
    } else {
      current += ch;
    }
  }
  if (current.length > 0) records.push(current);
  return records;
}

function parseHeaderCells(record: string): string[] {
  const cells: string[] = [];
  let current = "";
  let inQuotes = false;
  for (let i = 0; i < record.length; i += 1) {
    const ch = record[i];
    if (inQuotes) {
      if (ch === '"') {
        if (record[i + 1] === '"') {
          current += '"';
          i += 1;
        } else {
          inQuotes = false;
        }
      } else {
        current += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === ",") {
      cells.push(current.trim());
      current = "";
    } else {
      current += ch;
    }
  }
  cells.push(current.trim());
  return cells;
}

export function checkEmployeeCsv(csvText: string): EmployeeCsvCheck {
  const cleaned = csvText.replace(/^\uFEFF/, "");
  const records = splitRecords(cleaned);
  const headerRecord = records[0] ?? "";
  const headers = new Set(
    parseHeaderCells(headerRecord)
      .map((cell) => cell.replace(/^"|"$/g, "").trim().toLowerCase())
      .filter(Boolean),
  );
  const hasHeaderRow = headers.size > 0;
  const missingRequired = REQUIRED_IMPORT_HEADERS.filter(
    (header) => !headers.has(header.toLowerCase()),
  );
  const missingOptional = OPTIONAL_IMPORT_HEADERS.filter(
    (header) => !headers.has(header.toLowerCase()),
  );
  const rowCount = records.slice(1).filter((record) => record.trim().length > 0).length;
  return {
    missingRequired: hasHeaderRow ? missingRequired : [...REQUIRED_IMPORT_HEADERS],
    missingOptional,
    rowCount,
    rowLimitExceeded: rowCount > MAX_IMPORT_ROWS,
    hasHeaderRow,
  };
}

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
