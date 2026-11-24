// Acme attendance, leave requests and holidays.
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"

export async function seedAcmeWorkforce(acmeId: string, empDefs: any[], emps: Record<string, string>, empList: any[], lts: Record<string, string>, year: number) {
  // attendance (last 24 days)
  const active = empList.filter((e) => e.lastName !== "Mehta")
  for (let off = -24; off <= 0; off++) {
    const dt = d(off)
    if (isWeekend(dt)) continue
    const dateStr = fmt(dt)
    for (let i = 0; i < active.length; i++) {
      const el = active[i]
      const r = rand()
      let status: "PRESENT" | "ABSENT" | "LEAVE" | "LATE" = "PRESENT", checkIn: string | null = null, checkOut: string | null = null, late = 0
      if (r < 0.06) status = "ABSENT"
      else if (r < 0.11) status = "LEAVE"
      else {
        const h = 8 + (rand() < 0.09 ? 1 : rand() * 0.5) // 8:00–8:30 or ~9+
        const hh = Math.floor(h), mm = Math.floor((h % 1) * 60)
        late = hh >= 9 && mm > 15 ? (hh - 9) * 60 + (mm - 15) : 0
        if (late > 0) status = "LATE"
        checkIn = `${String(hh).padStart(2, "0")}:${String(mm).padStart(2, "0")}`
        if (off < 0 || i < 10) checkOut = `17:${String(45 + Math.floor(rand() * 14)).padStart(2, "0")}`
      }
      await db.attendanceRecord.create({
        data: {
          tenantId: acmeId, employeeId: el.id, date: dateStr, status,
          checkInAt: checkIn, checkOutAt: checkOut,
          workedMinutes: checkIn && checkOut ? 8 * 60 + Math.floor(rand() * 40) : null,
          lateMinutes: late || null, overtimeMinutes: rand() < 0.08 ? 45 : null,
        },
      })
    }
  }
  // today: one employee on approved leave
  await db.attendanceRecord.updateMany({ where: { tenantId: acmeId, date: fmt(today), employeeId: emps["Reddy"] }, data: { status: "LEAVE", checkInAt: null, checkOutAt: null } })

  // leave requests
  const lrDefs = [
    { last: "Reddy", code: "CL", start: -1, end: 2, days: 3, status: "APPROVED", approver: "Joshi", reason: "Family function out of town", decide: -3 },
    { last: "Patel", code: "SL", start: -12, end: -11, days: 2, status: "APPROVED", approver: "Joshi", reason: "Fever", decide: -13 },
    { last: "Iyer", code: "EL", start: -20, end: -13, days: 6, status: "APPROVED", approver: "Nair", reason: "Annual vacation", decide: -25 },
    { last: "Singh", code: "CL", start: 4, end: 5, days: 2, status: "PENDING", reason: "Personal errand — bank work" },
    { last: "Das", code: "SL", start: 7, end: 8, days: 2, status: "PENDING", reason: "Medical checkup" },
    { last: "Menon", code: "EL", start: 14, end: 21, days: 6, status: "PENDING", reason: "Trip to Kerala" },
    { last: "Patel", code: "CL", start: 9, end: 9, days: 1, status: "PENDING", reason: "Family event" },
    { last: "Gupta", code: "SL", start: -6, end: -6, days: 1, status: "REJECTED", approver: "Kumar", reason: "Mild fever", note: "Insufficient balance — apply as LWP", decide: -5 },
    { last: "Kulkarni", code: "CL", start: -9, end: -9, days: 1, status: "CANCELLED", reason: "Later cancelled" },
  ] as Array<{ last: string; code: string; start: number; end: number; days: number; status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED"; approver?: string; reason: string; note?: string; decide?: number }>
  for (const lr of lrDefs) {
    const empId = emps[lr.last]
    await db.leaveRequest.create({
      data: {
        tenantId: acmeId, employeeId: empId, leaveTypeId: lts[lr.code],
        startDate: fmt(d(lr.start)), endDate: fmt(d(lr.end)), days: lr.days, reason: lr.reason,
        status: lr.status, approverId: lr.approver ? emps[lr.approver] : null,
        decisionNote: lr.note, decidedAt: lr.decide != null ? d(lr.decide) : null,
        createdAt: d(lr.start - 6),
      },
    })
    if (lr.status === "APPROVED") {
      await db.leaveBalance.updateMany({
        where: { tenantId: acmeId, employeeId: empId, leaveTypeId: lts[lr.code], year },
        data: { used: { increment: lr.days } },
      })
    }
  }

  // holidays
  const holDefs = [
    { name: "Republic Day", date: `${year}-01-26`, type: "PUBLIC" },
    { name: "Holi", date: `${year + (today.getMonth() > 2 ? 1 : 0)}-03-14`, type: "PUBLIC" },
    { name: "Good Friday", date: `${year}-04-18`, type: "PUBLIC" },
    { name: "Independence Day", date: `${year}-08-15`, type: "PUBLIC" },
    { name: "Gandhi Jayanti", date: `${year}-10-02`, type: "PUBLIC" },
    { name: "Diwali Break", date: `${year}-10-21`, type: "PUBLIC" },
    { name: "Christmas", date: `${year}-12-25`, type: "PUBLIC" },
    { name: "Foundation Day", date: `${year}-06-12`, type: "COMPANY" },
    { name: "Wellness Day", date: `${year}-09-05`, type: "OPTIONAL" },
  ] as const
  for (const h of holDefs) await db.holiday.create({ data: { tenantId: acmeId, ...h } })
}
