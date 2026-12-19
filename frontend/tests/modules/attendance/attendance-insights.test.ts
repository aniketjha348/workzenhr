import { describe, expect, test } from "bun:test";

import {
  attendanceExceptions,
  correctionImpactLine,
  isResubmittable,
  lockForDate,
  periodLockMessage,
  safeEvidenceUrl,
} from "@/modules/attendance/ui/attendance-insights";
import type {
  AttendanceCorrectionDTO,
  AttendanceRecordDTO,
} from "@/modules/attendance/types";
import type {
  AttendancePeriodLockDTO,
  CorrectionPreviewResponse,
} from "@/modules/attendance/services/att-api";

function record(overrides: Partial<AttendanceRecordDTO>): AttendanceRecordDTO {
  return {
    id: "rec-1",
    employeeId: "emp-1",
    employeeName: "Asha Rao",
    employeeCode: "E-101",
    date: "2026-06-15",
    checkIn: null,
    checkOut: null,
    workedMinutes: null,
    status: "PRESENT",
    lateMinutes: 0,
    overtimeMinutes: 0,
    correctionStatus: null,
    source: "WEB",
    ...overrides,
  };
}

describe("safeEvidenceUrl", () => {
  test("accepts only http(s) links", () => {
    expect(safeEvidenceUrl("https://files.example.com/a.png")).toBe("https://files.example.com/a.png");
    expect(safeEvidenceUrl("http://files.example.com/a.png")).toBe("http://files.example.com/a.png");
    expect(safeEvidenceUrl("javascript:alert(1)")).toBeNull();
    expect(safeEvidenceUrl("data:text/html,<b>x</b>")).toBeNull();
    expect(safeEvidenceUrl("not a url")).toBeNull();
    expect(safeEvidenceUrl(null)).toBeNull();
  });
});

describe("correction impact copy", () => {
  const preview: CorrectionPreviewResponse = {
    attendanceId: "rec-1",
    date: "2026-06-15",
    currentStatus: "ABSENT",
    currentWorkedMinutes: null,
    newStatus: "PRESENT",
    newWorkedMinutes: 510,
    lateMinutes: 0,
    overtimeMinutes: 30,
    expectedMinutes: 480,
    currentLopDays: 1,
    newLopDays: 0,
    lopDelta: -1,
    shortfallMinutes: 0,
  };

  test("names the LOP direction and worked-vs-expected", () => {
    const line = correctionImpactLine(preview);
    expect(line).toContain("removes 1 LOP day");
    expect(line).toContain("(1 → 0, −1)");
    expect(line).toContain("8h 30m worked");
    expect(line).toContain("8h 00m expected");
    expect(line).not.toContain("short");
  });

  test("reports a shortfall when the new pair is under the shift", () => {
    const line = correctionImpactLine({ ...preview, newWorkedMinutes: 300, shortfallMinutes: 180 });
    expect(line).toContain("3h 00m short");
  });

  test("says unchanged when the LOP delta is zero", () => {
    const line = correctionImpactLine({ ...preview, currentLopDays: 0, newLopDays: 0, lopDelta: 0 });
    expect(line).toContain("LOP unchanged (0 days)");
  });
});

describe("period locks", () => {
  const lock: AttendancePeriodLockDTO = {
    periodMonth: 6,
    periodYear: 2026,
    status: "PAID",
    lockedAt: "2026-06-10T12:00:00",
    payGroupId: null,
  };

  test("matches a date to its payroll month", () => {
    expect(lockForDate([lock], "2026-06-15")?.status).toBe("PAID");
    expect(lockForDate([lock], "2026-07-01")).toBeNull();
    expect(lockForDate([], "2026-06-15")).toBeNull();
    expect(lockForDate(undefined, "2026-06-15")).toBeNull();
  });

  test("message names the period and run status", () => {
    expect(periodLockMessage(lock)).toBe(
      "Payroll for June 2026 is locked (PAID) — attendance edits are blocked."
    );
  });
});

describe("attendanceExceptions", () => {
  test("flags half-finished punches only", () => {
    const exceptions = attendanceExceptions([
      record({ id: "open", employeeName: "Vikram Shah", checkIn: "2026-06-15T09:00:00" }),
      record({ id: "out-only", employeeName: "Asha Rao", checkOut: "2026-06-15T18:00:00" }),
      record({
        id: "complete",
        employeeName: "Zoya Khan",
        checkIn: "2026-06-15T09:00:00",
        checkOut: "2026-06-15T18:00:00",
      }),
      record({ id: "absent", employeeName: "Ravi Kumar", status: "ABSENT" }),
    ]);

    expect(exceptions.map((e) => [e.record.id, e.kind])).toEqual([
      ["out-only", "MISSING_CHECK_IN"],
      ["open", "MISSING_CHECK_OUT"],
    ]);
  });
});

describe("isResubmittable", () => {
  test("only rejected requests can be requested again", () => {
    const base = { status: "REJECTED" } as AttendanceCorrectionDTO;
    expect(isResubmittable(base)).toBe(true);
    expect(isResubmittable({ ...base, status: "PENDING" })).toBe(false);
    expect(isResubmittable({ ...base, status: "APPROVED" })).toBe(false);
  });
});
