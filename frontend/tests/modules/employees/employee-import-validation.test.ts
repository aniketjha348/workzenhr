import { describe, expect, test } from "bun:test";

import {
  checkEmployeeCsv,
  formatFileSize,
  MAX_IMPORT_ROWS,
} from "@/modules/employees/ui/employee-import-validation";

describe("checkEmployeeCsv", () => {
  test("accepts a valid template with required headers", () => {
    const csv = [
      "firstName,lastName,email,phone,department,designation,joiningDate,employmentType",
      "Priya,Patel,priya@example.com,+91 90000 00000,Engineering,Engineer,2026-12-01,FULL_TIME",
      "Rohan,Mehta,rohan@example.com,,Sales,Executive,2026-12-05,FULL_TIME",
    ].join("\n");
    const check = checkEmployeeCsv(csv);
    expect(check.missingRequired).toEqual([]);
    expect(check.missingOptional).toEqual([]);
    expect(check.rowCount).toBe(2);
    expect(check.rowLimitExceeded).toBe(false);
    expect(check.hasHeaderRow).toBe(true);
  });

  test("matches headers case-insensitively and strips a UTF-8 BOM", () => {
    const csv = "\uFEFFFirstname,LASTNAME,joiningdate\nAsha,Rao,2026-01-10\n";
    const check = checkEmployeeCsv(csv);
    expect(check.missingRequired).toEqual([]);
    expect(check.missingOptional).toEqual(["email", "phone", "department", "designation", "employmentType"]);
  });

  test("reports every missing required header", () => {
    const check = checkEmployeeCsv("firstName,email\nAsha,asha@example.com\n");
    expect(check.missingRequired).toEqual(["lastName", "joiningDate"]);
  });

  test("counts quoted newlines as part of one row", () => {
    const csv = 'firstName,lastName,joiningDate\nAsha,"Rao\nSecond line",2026-01-10\n';
    expect(checkEmployeeCsv(csv).rowCount).toBe(1);
  });

  test("ignores blank data rows and reports empty files", () => {
    expect(checkEmployeeCsv("firstName,lastName,joiningDate\n\n\n").rowCount).toBe(0);
    const empty = checkEmployeeCsv("");
    expect(empty.hasHeaderRow).toBe(false);
    expect(empty.missingRequired).toEqual(["firstName", "lastName", "joiningDate"]);
  });

  test("flags files over the backend row cap", () => {
    const lines = ["firstName,lastName,joiningDate"];
    for (let i = 0; i <= MAX_IMPORT_ROWS; i += 1) lines.push(`First${i},Last${i},2026-01-10`);
    const check = checkEmployeeCsv(lines.join("\n"));
    expect(check.rowCount).toBe(MAX_IMPORT_ROWS + 1);
    expect(check.rowLimitExceeded).toBe(true);
  });
});

describe("formatFileSize", () => {
  test("formats bytes, kilobytes and megabytes", () => {
    expect(formatFileSize(512)).toBe("512 B");
    expect(formatFileSize(1536)).toBe("1.5 KB");
    expect(formatFileSize(2 * 1024 * 1024)).toBe("2.00 MB");
  });
});
