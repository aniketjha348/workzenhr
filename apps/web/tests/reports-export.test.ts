import { describe, expect, test } from "bun:test"
import { buildReportCsv, isReportType, REPORT_TYPES } from "../src/lib/server/reports"

describe("REPORT-EXPORT-01 CSV export", () => {
  test("every report type is exportable and validated", () => {
    expect(REPORT_TYPES).toEqual(["headcount", "attendance", "leave", "payroll", "attrition", "recruitment"])
    for (const t of REPORT_TYPES) expect(isReportType(t)).toBe(true)
    expect(isReportType("made-up")).toBe(false)
  })

  test("distribution reports serialize as section/bucket/count rows", () => {
    const { header, rows } = buildReportCsv("headcount", {
      total: 12,
      byDepartment: [{ name: "Engineering", count: 7 }, { name: "Unassigned", count: 5 }],
      byStatus: [{ status: "ACTIVE", count: 12 }],
      byType: [{ type: "FULL_TIME", count: 12 }],
      hires: [{ month: "Jan", count: 2 }],
    })
    expect(header).toEqual(["Section", "Bucket", "Count"])
    expect(rows).toContainEqual(["department", "Engineering", 7])
    expect(rows).toContainEqual(["employment_status", "ACTIVE", 12])
    expect(rows).toContainEqual(["hires", "Jan", 2])
    expect(rows).toContainEqual(["total", "employees", 12])
    // buckets must sum to the reported total
    const deptSum = rows.filter((r) => r[0] === "department").reduce((s, r) => s + Number(r[2]), 0)
    expect(deptSum).toBe(12)
  })

  test("payroll runs keep real columns instead of collapsing to counts", () => {
    const { header, rows } = buildReportCsv("payroll", {
      runs: [{ period: "2026-01", status: "PAID", employees: 10, gross: 500000, deductions: 80000, net: 420000 }],
    })
    expect(header).toEqual(["Period", "Status", "Employees", "Gross", "Deductions", "Net"])
    expect(rows[0]).toEqual(["2026-01", "PAID", 10, 500000, 80000, 420000])
  })

  test("attendance export keeps the present/absent split per day", () => {
    const { rows } = buildReportCsv("attendance", {
      byStatus: { PRESENT: 40, ABSENT: 5 },
      daily: [{ date: "11-26", present: 9, absent: 1 }],
      attendanceRate: 88,
    })
    expect(rows).toContainEqual(["status", "PRESENT", 40])
    expect(rows).toContainEqual(["daily_present", "11-26", 9])
    expect(rows).toContainEqual(["daily_absent", "11-26", 1])
    expect(rows).toContainEqual(["summary", "attendance_rate_percent", 88])
  })

  test("attrition export includes the summary metrics", () => {
    const { rows } = buildReportCsv("attrition", {
      activeEmployees: 50, totalExits: 5, attritionRate: 9.1, avgTenureMonths: 20, exits: [{ month: "Jun", count: 1 }],
    })
    expect(rows).toContainEqual(["summary", "attrition_rate_percent", 9.1])
    expect(rows).toContainEqual(["summary", "avg_tenure_months", 20])
  })
})
