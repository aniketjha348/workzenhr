// ---------------------------------------------------------------------------
// Seed: platform owner, plans, and demo tenants with rich data.
// Run: bun prisma/seed.ts
// ---------------------------------------------------------------------------
import { PrismaClient } from "@prisma/client"
import { hashPassword } from "../src/lib/server/passwords"
import { computePayslip, pickEffectiveRules, unworkedDaysForPeriod } from "../src/lib/payroll-engine"
import { STATUTORY_FY2025_26, STATUTORY_FY2026_27, statutoryRulesEffectiveOn } from "../src/lib/statutory-defaults"
import { mkdirSync, writeFileSync } from "fs"
import { join } from "path"

const db = new PrismaClient()

// deterministic pseudo-random
function rng(seed: number) {
  let s = seed >>> 0
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0
    return s / 4294967296
  }
}
const rand = rng(20250707)
const pick = <T>(arr: T[]): T => arr[Math.floor(rand() * arr.length)]

// date helpers (local-time based, sandbox timezone)
const DAY = 86400000
const today = new Date()
today.setHours(0, 0, 0, 0)
const d = (offsetDays: number) => new Date(today.getTime() + offsetDays * DAY)
const fmt = (dt: Date) => `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`
const iso = (dt: Date) => dt.toISOString()
const monthKey = (offsetMonths: number) => {
  const dt = new Date(today.getFullYear(), today.getMonth() + offsetMonths, 1)
  return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
}
const isWeekend = (dt: Date) => dt.getDay() === 0 || dt.getDay() === 6

// Statutory rules come from src/lib/statutory-defaults.ts (shared with
// provisioning) — FY 2025-26 v1 + FY 2026-27 v2, both effective-dated so
// runs resolve the set in force for their period (Mar 2026 → v1, Sep+ → v2).

interface EmpSeed {
  first: string; last: string; designation: string; dept: string; managerLast?: string
  joinYearsAgo: number; dob: string; gross: number; gender: string; loc: string
}

async function main() {
  console.log("Seeding WorkZenHR platform…")
  const storageRoot = join(process.cwd(), "db", "storage")
  mkdirSync(storageRoot, { recursive: true })

  // ---------------- Global setting ----------------
  await db.globalSetting.upsert({
    where: { id: "global" },
    create: {
      id: "global",
      data: JSON.stringify({
        brandName: "WorkZenHR",
        supportEmail: "support@workzenhr.in",
        rootDomain: "workzenhr.in",
        email: { provider: "SMTP", fromAddress: "no-reply@workzenhr.in", configured: true },
        notifications: { leaveRequests: true, payrollEvents: true, announcements: true },
        featureFlags: { ess: true, recruitment: true, performance: true, documents: true, payrollIndia: true },
        maintenanceMode: false,
      }),
    },
    update: {
      data: JSON.stringify({
        brandName: "WorkZenHR",
        supportEmail: "support@workzenhr.in",
        rootDomain: "workzenhr.in",
        email: { provider: "SMTP", fromAddress: "no-reply@workzenhr.in", configured: true },
        notifications: { leaveRequests: true, payrollEvents: true, announcements: true },
        featureFlags: { ess: true, recruitment: true, performance: true, documents: true, payrollIndia: true },
        maintenanceMode: false,
      }),
    },
  })

  // ---------------- Plans ----------------
  const planData = [
    { code: "STARTER", name: "Starter", description: "Get your team organized with core HR, attendance and leave — free forever.", priceMonthly: 0, priceAnnual: 0, maxEmployees: 10, trialDays: 0, sortOrder: 1, features: ["Core HR & employee records", "Attendance & leave management", "Employee self-service", "Holidays & announcements", "Community support"] },
    { code: "PROFESSIONAL", name: "Professional", description: "Everything in Starter plus payroll, shifts and standard reporting.", priceMonthly: 99, priceAnnual: 990, maxEmployees: 0, trialDays: 14, sortOrder: 2, features: ["Everything in Starter", "Payroll engine & payslips (EPF/ESI/PT/TDS)", "Versioned statutory rules & LOP proration", "Configurable salary structures", "Shifts & overtime policies", "Standard reports & CSV export", "Email support"] },
    { code: "BUSINESS", name: "Business", description: "Advanced HR operations: recruitment ATS, performance and documents.", priceMonthly: 179, priceAnnual: 1790, maxEmployees: 0, trialDays: 14, sortOrder: 3, features: ["Everything in Professional", "Recruitment & applicant tracking", "Performance reviews, goals & OKRs", "Document vault with access control", "Advanced analytics", "Priority support"] },
    { code: "ENTERPRISE", name: "Enterprise", description: "For large organizations with advanced security and control needs.", priceMonthly: 299, priceAnnual: 2990, maxEmployees: 0, trialDays: 0, sortOrder: 4, features: ["Everything in Business", "SSO & SCIM provisioning", "Custom domain mapping", "Audit log exports & DPA", "Dedicated success manager", "99.9% uptime SLA"] },
  ]
  const plans: Record<string, string> = {}
  for (const p of planData) {
    const row = await db.plan.upsert({ where: { code: p.code }, create: { ...p, features: JSON.stringify(p.features) }, update: { ...p, features: JSON.stringify(p.features) } })
    plans[p.code] = row.id
  }

  // ---------------- Platform users ----------------
  await db.platformUser.upsert({
    where: { email: "admin@workzenhr.in" },
    create: { email: "admin@workzenhr.in", name: "Ishaan Verma", passwordHash: hashPassword("SuperAdmin@123"), role: "SUPER_ADMIN", status: "ACTIVE" },
    update: { passwordHash: hashPassword("SuperAdmin@123") },
  })
  await db.platformUser.upsert({
    where: { email: "support@workzenhr.in" },
    create: { email: "support@workzenhr.in", name: "Farah Khan", passwordHash: hashPassword("Support@123"), role: "SUPPORT", status: "ACTIVE" },
    update: { passwordHash: hashPassword("Support@123") },
  })
  await db.platformUser.upsert({
    where: { email: "finance@workzenhr.in" },
    create: { email: "finance@workzenhr.in", name: "Nikhil Bose", passwordHash: hashPassword("Finance@123"), role: "FINANCE", status: "ACTIVE" },
    update: { passwordHash: hashPassword("Finance@123") },
  })

  // remove platform users left over from the previous brand domain (rebrand cleanup)
  await db.platformUser.deleteMany({ where: { email: { endsWith: "@meridianhr.io" } } })
  await db.platformUser.deleteMany({ where: { email: { endsWith: "@workzenhr.io" } } })

  // wipe previous data (idempotent reseed) — children before parents
  await db.platformAuditLog.deleteMany()
  await db.payment.deleteMany()
  await db.subscription.deleteMany()
  await db.interview.deleteMany()
  await db.application.deleteMany()
  await db.candidate.deleteMany()
  await db.jobOpening.deleteMany()
  await db.performanceReview.deleteMany()
  await db.goal.deleteMany()
  await db.announcement.deleteMany()
  await db.documentFile.deleteMany()
  await db.notificationMsg.deleteMany()
  await db.tenantAuditLog.deleteMany()
  await db.tenantSetting.deleteMany()
  await db.payslip.deleteMany()
  await db.payrollRun.deleteMany()
  await db.salaryStructure.deleteMany()
  await db.payrollRule.deleteMany()
  await db.leaveRequest.deleteMany()
  await db.leaveBalance.deleteMany()
  await db.leaveType.deleteMany()
  await db.holiday.deleteMany()
  await db.attendanceRecord.deleteMany()
  await db.shift.deleteMany()
  await db.authSession.deleteMany()
  await db.tenantUser.deleteMany()
  await db.employee.deleteMany()
  await db.designation.deleteMany()
  await db.department.deleteMany()
  await db.tenant.deleteMany()

  const audit = (actorEmail: string, actorRole: string, action: string, entityType?: string, entityId?: string, tenantSlug?: string) =>
    db.platformAuditLog.create({ data: { actorEmail, actorRole, action, entityType, entityId, tenantSlug } })

  // =====================================================================
  // TENANT 1 — Acme Industries (rich demo data)
  // =====================================================================
  const acme = await db.tenant.create({
    data: {
      slug: "acme", name: "Acme Industries Pvt. Ltd.", status: "ACTIVE",
      ownerName: "Aarav Mehta", ownerEmail: "owner@acme.com",
      branding: JSON.stringify({ logoText: "Acme Industries", accent: "emerald" }),
      provisionedAt: d(-185), createdAt: d(-185),
      settings: JSON.stringify({ setupComplete: true }),
    },
  })
  await db.tenantSetting.create({ data: { tenantId: acme.id, data: JSON.stringify({ workHoursPerDay: 8, weekStart: "MONDAY", workDays: ["MON", "TUE", "WED", "THU", "FRI"], fiscalYearStart: "APRIL", address: "9th Floor, Prestige Tech Park, Bengaluru 560103", employeeCodePrefix: "ACME" }) } })

  const acmeSub = await db.subscription.create({
    data: {
      tenantId: acme.id, planId: plans.PROFESSIONAL, status: "ACTIVE", billingCycle: "MONTHLY",
      startedAt: d(-183), renewsAt: d(20),
    },
  })
  for (let i = 6; i >= 1; i--) {
    // Ravi Teja joined Sep 2026 — invoices from Oct onward bill 16 seats
    const seats = i <= 2 ? 16 : 15
    const amount = 99 * seats
    await db.payment.create({
      data: {
        tenantId: acme.id, subscriptionId: acmeSub.id, invoiceNumber: `INV-2025-${String(100 + (7 - i)).padStart(4, "0")}`,
        amount, status: "PAID", provider: "RAZORPAY", reference: `pay_${Math.floor(rand() * 1e9).toString(36)}`,
        description: `WorkZenHR Professional — monthly subscription (${seats} seats)`, paidAt: d(-30 * i + 3), createdAt: d(-30 * i),
      },
    })
  }
  await audit("admin@workzenhr.in", "SUPER_ADMIN", "tenant.created", "Tenant", acme.slug, "acme")
  await audit("finance@workzenhr.in", "FINANCE", "subscription.assigned", "Subscription", acmeSub.id, "acme")

  // departments & designations
  const deptDefs = [
    { name: "Engineering", description: "Product engineering, platform and QA" },
    { name: "Sales", description: "Revenue, partnerships and growth" },
    { name: "People", description: "HR operations and talent" },
    { name: "Finance", description: "Accounting, payroll and compliance" },
    { name: "Design", description: "Product design and brand" },
    { name: "Operations", description: "IT, facilities and support" },
  ]
  const depts: Record<string, string> = {}
  for (const dd of deptDefs) {
    const row = await db.department.create({ data: { tenantId: acme.id, ...dd } })
    depts[dd.name] = row.id
  }
  const desigDefs = [
    { title: "Chief Executive Officer", level: 10 }, { title: "Chief Technology Officer", level: 10 },
    { title: "Engineering Manager", level: 7 }, { title: "Senior Software Engineer", level: 6 },
    { title: "Software Engineer", level: 4 }, { title: "QA Engineer", level: 4 },
    { title: "Sales Manager", level: 7 }, { title: "Account Executive", level: 4 },
    { title: "HR Manager", level: 7 }, { title: "HR Executive", level: 4 },
    { title: "Finance Manager", level: 7 }, { title: "Accountant", level: 4 },
    { title: "Product Designer", level: 5 }, { title: "IT Support Engineer", level: 3 },
  ]
  const desigs: Record<string, string> = {}
  for (const dd of desigDefs) {
    const row = await db.designation.create({ data: { tenantId: acme.id, ...dd, departmentId: dd.title.includes("CEO") ? null : null } })
    desigs[dd.title] = row.id
  }

  // employees
  const empDefs: EmpSeed[] = [
    { first: "Aarav", last: "Mehta", designation: "Chief Executive Officer", dept: "Engineering", joinYearsAgo: 6.5, dob: "1984-03-14", gross: 240000, gender: "MALE", loc: "Bengaluru" },
    { first: "Rohan", last: "Sharma", designation: "Chief Technology Officer", dept: "Engineering", managerLast: "Mehta", joinYearsAgo: 5.8, dob: "1986-07-02", gross: 195000, gender: "MALE", loc: "Bengaluru" },
    { first: "Kavya", last: "Nair", designation: "Engineering Manager", dept: "Engineering", managerLast: "Sharma", joinYearsAgo: 4.2, dob: "1990-09-21", gross: 145000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Arjun", last: "Reddy", designation: "Senior Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 3.4, dob: "1992-01-30", gross: 92000, gender: "MALE", loc: "Bengaluru" },
    { first: "Priya", last: "Iyer", designation: "Senior Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 2.9, dob: "1993-05-11", gross: 88000, gender: "FEMALE", loc: "Pune" },
    { first: "Vikram", last: "Singh", designation: "Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 1.4, dob: "1996-11-08", gross: 52000, gender: "MALE", loc: "Bengaluru" },
    { first: "Ananya", last: "Das", designation: "Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 0.8, dob: "1997-08-19", gross: 48000, gender: "FEMALE", loc: "Remote" },
    { first: "Dev", last: "Patel", designation: "QA Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 2.1, dob: "1994-02-27", gross: 56000, gender: "MALE", loc: "Ahmedabad" },
    { first: "Neha", last: "Kulkarni", designation: "Sales Manager", dept: "Sales", managerLast: "Mehta", joinYearsAgo: 3.8, dob: "1988-12-05", gross: 118000, gender: "FEMALE", loc: "Mumbai" },
    { first: "Karthik", last: "Menon", designation: "Account Executive", dept: "Sales", managerLast: "Kulkarni", joinYearsAgo: 1.9, dob: "1993-06-23", gross: 64000, gender: "MALE", loc: "Mumbai" },
    { first: "Sneha", last: "Joshi", designation: "HR Manager", dept: "People", managerLast: "Mehta", joinYearsAgo: 4.6, dob: "1989-04-17", gross: 105000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Meera", last: "Pillai", designation: "HR Executive", dept: "People", managerLast: "Joshi", joinYearsAgo: 1.2, dob: "1995-10-02", gross: 44000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Rajesh", last: "Kumar", designation: "Finance Manager", dept: "Finance", managerLast: "Mehta", joinYearsAgo: 5.1, dob: "1985-09-30", gross: 132000, gender: "MALE", loc: "Bengaluru" },
    { first: "Sanjay", last: "Gupta", designation: "Accountant", dept: "Finance", managerLast: "Kumar", joinYearsAgo: 2.6, dob: "1991-07-15", gross: 58000, gender: "MALE", loc: "Delhi" },
    { first: "Divya", last: "Rao", designation: "Product Designer", dept: "Design", managerLast: "Sharma", joinYearsAgo: 2.3, dob: "1994-03-09", gross: 78000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Ravi", last: "Teja", designation: "IT Support Engineer", dept: "Operations", managerLast: "Mehta", joinYearsAgo: 0.3, dob: "1999-05-06", gross: 18500, gender: "MALE", loc: "Hyderabad" },
  ]
  const emps: Record<string, string> = {} // lastName -> id
  const empList: { id: string; lastName: string; gross: number; dept: string }[] = []
  let codeN = 1
  for (const e of empDefs) {
    const joining = new Date(today.getFullYear(), today.getMonth() - Math.round(e.joinYearsAgo * 12) + 2, 12)
    const row = await db.employee.create({
      data: {
        tenantId: acme.id, employeeCode: `ACME-E${String(codeN++).padStart(3, "0")}`,
        firstName: e.first, lastName: e.last, email: `${e.first.toLowerCase()}.${e.last.toLowerCase()}@acme.com`,
        phone: `+91 9${Math.floor(rand() * 9e8 + 1e8)}`, dob: e.dob, gender: e.gender,
        departmentId: depts[e.dept], designationId: desigs[e.designation],
        joiningDate: fmt(joining), employmentStatus: "ACTIVE", employmentType: "FULL_TIME",
        workLocation: e.loc, address: pick(["Indiranagar, Bengaluru", "Koramangala, Bengaluru", "Powai, Mumbai", "Kalyani Nagar, Pune"]),
        bloodGroup: pick(["A+", "B+", "O+", "AB+"]), maritalStatus: pick(["Single", "Married"]),
        emergencyContact: JSON.stringify({ name: pick(["Spouse", "Parent", "Sibling"]), relation: pick(["Spouse", "Father", "Mother", "Sibling"]), phone: `+91 8${Math.floor(rand() * 9e8 + 1e8)}` }),
      },
    })
    emps[e.last] = row.id
    empList.push({ id: row.id, lastName: e.last, gross: e.gross, dept: e.dept })
  }
  // set managers + department heads
  for (const e of empDefs) {
    if (e.managerLast) await db.employee.update({ where: { id: emps[e.last] }, data: { managerId: emps[e.managerLast] } })
  }
  await db.department.updateMany({ where: { tenantId: acme.id, name: "Engineering" }, data: { headId: emps["Sharma"] } })
  await db.department.updateMany({ where: { tenantId: acme.id, name: "Sales" }, data: { headId: emps["Kulkarni"] } })
  await db.department.updateMany({ where: { tenantId: acme.id, name: "People" }, data: { headId: emps["Joshi"] } })
  await db.department.updateMany({ where: { tenantId: acme.id, name: "Finance" }, data: { headId: emps["Kumar"] } })
  await db.department.updateMany({ where: { tenantId: acme.id, name: "Design" }, data: { headId: emps["Rao"] } })

  // tenant users (workspace accounts)
  const userDefs = [
    { email: "owner@acme.com", name: "Aarav Mehta", role: "OWNER", emp: "Mehta" },
    { email: "hr@acme.com", name: "Sneha Joshi", role: "HR_ADMIN", emp: "Joshi" },
    { email: "payroll@acme.com", name: "Rajesh Kumar", role: "PAYROLL_ADMIN", emp: "Kumar" },
    { email: "recruiter@acme.com", name: "Meera Pillai", role: "RECRUITER", emp: "Pillai" },
    { email: "employee@acme.com", name: "Vikram Singh", role: "EMPLOYEE", emp: "Singh" },
    { email: "manager@acme.com", name: "Kavya Nair", role: "DEPT_MANAGER", emp: "Nair" },
  ]
  const pw = hashPassword("Acme@123")
  for (const u of userDefs) {
    await db.tenantUser.create({ data: { tenantId: acme.id, email: u.email, name: u.name, passwordHash: pw, role: u.role, status: "ACTIVE", employeeId: emps[u.emp] } })
  }

  // shifts
  for (const s of [
    { name: "General (9–6)", startTime: "09:00", endTime: "18:00", breakMinutes: 45, graceMinutes: 15 },
    { name: "Early (7–4)", startTime: "07:00", endTime: "16:00", breakMinutes: 45, graceMinutes: 15 },
    { name: "Late (11–8)", startTime: "11:00", endTime: "20:00", breakMinutes: 45, graceMinutes: 15 },
  ]) await db.shift.create({ data: { tenantId: acme.id, ...s } })

  // leave types + balances
  const ltDefs = [
    { code: "EL", name: "Earned / Privileged Leave", annualDays: 15, paid: true },
    { code: "CL", name: "Casual Leave", annualDays: 12, paid: true },
    { code: "SL", name: "Sick Leave", annualDays: 10, paid: true },
    { code: "LWP", name: "Leave Without Pay", annualDays: 0, paid: false },
  ]
  const lts: Record<string, string> = {}
  for (const lt of ltDefs) {
    const row = await db.leaveType.create({ data: { tenantId: acme.id, ...lt } })
    lts[lt.code] = row.id
  }
  const year = today.getFullYear()
  for (const el of empList) {
    for (const lt of ltDefs.filter((l) => l.code !== "LWP")) {
      await db.leaveBalance.create({ data: { tenantId: acme.id, employeeId: el.id, leaveTypeId: lts[lt.code], year, entitled: lt.annualDays, used: 0 } })
    }
  }

  // attendance (last 24 days)
  const active = empList.filter((e) => e.lastName !== "Mehta")
  for (let off = -24; off <= 0; off++) {
    const dt = d(off)
    if (isWeekend(dt)) continue
    const dateStr = fmt(dt)
    for (let i = 0; i < active.length; i++) {
      const el = active[i]
      const r = rand()
      let status = "PRESENT", checkIn: string | null = null, checkOut: string | null = null, late = 0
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
          tenantId: acme.id, employeeId: el.id, date: dateStr, status,
          checkInAt: checkIn, checkOutAt: checkOut,
          workedMinutes: checkIn && checkOut ? 8 * 60 + Math.floor(rand() * 40) : null,
          lateMinutes: late || null, overtimeMinutes: rand() < 0.08 ? 45 : null,
        },
      })
    }
  }
  // today: one employee on approved leave
  await db.attendanceRecord.updateMany({ where: { tenantId: acme.id, date: fmt(today), employeeId: emps["Reddy"] }, data: { status: "LEAVE", checkInAt: null, checkOutAt: null } })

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
  ]
  for (const lr of lrDefs) {
    const empId = emps[lr.last]
    await db.leaveRequest.create({
      data: {
        tenantId: acme.id, employeeId: empId, leaveTypeId: lts[lr.code],
        startDate: fmt(d(lr.start)), endDate: fmt(d(lr.end)), days: lr.days, reason: lr.reason,
        status: lr.status, approverId: lr.approver ? emps[lr.approver] : null,
        decisionNote: lr.note, decidedAt: lr.decide != null ? d(lr.decide) : null,
        createdAt: d(lr.start - 6),
      },
    })
    if (lr.status === "APPROVED") {
      await db.leaveBalance.updateMany({
        where: { tenantId: acme.id, employeeId: empId, leaveTypeId: lts[lr.code], year },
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
  ]
  for (const h of holDefs) await db.holiday.create({ data: { tenantId: acme.id, ...h } })

  // salary structures + payroll rules (versioned, effective-dated) + payroll runs
  const ruleRows: { key: string; name: string; config: string; version: number; effectiveFrom: string; isActive: boolean }[] = []
  for (const def of [...STATUTORY_FY2025_26, ...STATUTORY_FY2026_27]) {
    const row = await db.payrollRule.create({
      data: {
        tenantId: acme.id, key: def.key, name: def.name, category: "STATUTORY",
        config: JSON.stringify(def.config), version: def.version, effectiveFrom: def.effectiveFrom, isActive: true,
      },
    })
    ruleRows.push({ key: row.key, name: row.name, config: row.config, version: row.version, effectiveFrom: row.effectiveFrom, isActive: row.isActive })
  }
  for (const el of empList) {
    const e = empDefs.find((x) => x.last === el.lastName)!
    await db.salaryStructure.create({
      data: {
        tenantId: acme.id, employeeId: el.id, effectiveFrom: `${year}-04-01`,
        grossMonthly: e.gross, basicPercent: e.gross > 100000 ? 45 : 50, hraPercent: e.gross > 100000 ? 18 : 20,
        components: JSON.stringify([]),
      },
    })
  }
  // LOP sources for seeded runs: attendance (current month) + joining proration
  const lopFor = async (empId: string, period: string) => {
    const absentish = await db.attendanceRecord.findMany({ where: { tenantId: acme.id, employeeId: empId, date: { startsWith: period } }, select: { status: true } })
    let lop = 0
    for (const a of absentish) {
      if (a.status === "ABSENT") lop += 1
      else if (a.status === "HALF_DAY") lop += 0.5
    }
    return lop
  }

  async function createPayrollRun(period: string, status: string, processedBy: string, approvedBy?: string) {
    // effective-dated rule set for this period (Mar 2026 → v1, from Apr 2026 → v2)
    const { map: effRules, stamps: ruleStamps } = pickEffectiveRules(ruleRows, period)
    const [py, pm] = period.split("-").map(Number)
    const isDraft = status === "DRAFT"
    const run = await db.payrollRun.create({
      data: {
        tenantId: acme.id, period, status, processedBy, approvedBy,
        processedAt: isDraft ? d(-3) : new Date(py, pm, 1), // processed on the 1st after month end
        approvedAt: status !== "DRAFT" ? new Date(py, pm, 2) : null,
        paidAt: status === "PAID" ? new Date(py, pm, 5) : null,
      },
    })
    let tg = 0, td = 0, tn = 0
    let empCount = 0
    for (const el of empList) {
      const e = empDefs.find((x) => x.last === el.lastName)!
      const employee = await db.employee.findUnique({ where: { id: el.id }, select: { joiningDate: true } })
      // eligibility: joined by period end (joining-proration applied as LOP days)
      if (!employee || employee.joiningDate > `${period}-31`) continue
      const lop = (await lopFor(el.id, period)) + unworkedDaysForPeriod(period, employee.joiningDate, null)
      const calc = computePayslip({ grossMonthly: e.gross, basicPercent: e.gross > 100000 ? 45 : 50, hraPercent: e.gross > 100000 ? 18 : 20, components: [], period, lopDays: lop }, effRules)
      await db.payslip.create({
        data: {
          tenantId: acme.id, payrollRunId: run.id, employeeId: el.id,
          gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
          earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions),
          taxBreakup: JSON.stringify({ ...calc.taxBreakup, rules: ruleStamps }),
        },
      })
      tg += calc.gross; td += calc.totalDeductions; tn += calc.netPay
      empCount++
    }
    await db.payrollRun.update({ where: { id: run.id }, data: { employeeCount: empCount, totalGross: tg, totalDeductions: td, totalNet: tn } })
    return run
  }
  // Mar 2026 (FY 2025-26 → v1 rules) — demonstrates effective-dated switching
  await createPayrollRun("2026-03", "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(-2), "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(-1), "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(0), "DRAFT", "payroll@acme.com")

  // recruitment
  const jobDefs = [
    { title: "Senior Frontend Engineer", dept: "Engineering", loc: "Bengaluru", openings: 2, min: 70000, max: 95000, status: "OPEN", desc: "Own our design-system and dashboard experience. React, TypeScript, Next.js." },
    { title: "Backend Engineer (Go)", dept: "Engineering", loc: "Remote (India)", openings: 1, min: 65000, max: 85000, status: "OPEN", desc: "Build high-throughput payroll calculation pipelines." },
    { title: "Product Designer", dept: "Design", loc: "Bengaluru", openings: 1, min: 55000, max: 72000, status: "OPEN", desc: "Craft premium, accessible HR workflows end-to-end." },
    { title: "Enterprise Account Executive", dept: "Sales", loc: "Mumbai", openings: 3, min: 60000, max: 90000, status: "OPEN", desc: "Mid-market and enterprise SaaS sales." },
    { title: "QA Automation Engineer", dept: "Engineering", loc: "Ahmedabad", openings: 1, min: 45000, max: 60000, status: "ON_HOLD", desc: "Playwright-based test automation." },
  ]
  const jobs: string[] = []
  for (const j of jobDefs) {
    const { dept, loc, min, max, desc, ...rest } = j
    const row = await db.jobOpening.create({ data: { tenantId: acme.id, ...rest, location: loc, minSalary: min, maxSalary: max, description: desc, departmentId: depts[dept], hiringManagerId: dept === "Engineering" ? emps["Nair"] : dept === "Sales" ? emps["Kulkarni"] : emps["Sharma"] } })
    jobs.push(row.id)
  }
  const candDefs = [
    ["Nikhil", "Agarwal", "APPLIED"], ["Ritika", "Saxena", "APPLIED"], ["Imran", "Sheikh", "APPLIED"], ["Ayesha", "Malik", "APPLIED"],
    ["Tarun", "Bhatia", "SCREENING"], ["Shreya", "Bansal", "SCREENING"], ["Aditya", "Chopra", "SCREENING"],
    ["Manasi", "Deshpande", "INTERVIEW"], ["Yash", "Trivedi", "INTERVIEW"], ["Pooja", "Arora", "INTERVIEW"],
    ["Rahul", "Sethi", "OFFER"], ["Gaurav", "Malhotra", "HIRED"], ["Naina", "Suri", "REJECTED"],
  ] as const
  const stageOf = (s: string) => s
  const candIds: Record<string, string> = {}
  for (let i = 0; i < candDefs.length; i++) {
    const [f, l, st] = candDefs[i]
    const email = `${f.toLowerCase()}.${l.toLowerCase()}@gmail.com`
    const c = await db.candidate.create({
      data: { tenantId: acme.id, firstName: f, lastName: l, email, phone: `+91 7${Math.floor(rand() * 9e8 + 1e8)}`, source: pick(["CAREER_PAGE", "REFERRAL", "LINKEDIN", "AGENCY"]), resumeName: `${f}_${l}_Resume.pdf` },
    })
    candIds[l] = c.id
    const jobIdx = i % 4
    const rating = st === "HIRED" ? 5 : st === "REJECTED" ? 2 : st === "OFFER" ? 4 : 4 - Math.floor(rand() * 2)
    const app = await db.application.create({
      data: { tenantId: acme.id, jobOpeningId: jobs[jobIdx], candidateId: c.id, stage: stageOf(st), rating, notes: st === "REJECTED" ? "Strong on tools, weak on system design." : null, appliedAt: d(-(10 + i * 3)) },
    })
    if (st === "INTERVIEW") {
      await db.interview.create({
        data: { tenantId: acme.id, applicationId: app.id, round: 1, scheduledFor: iso(d(1 + Math.floor(rand() * 5))).replace(/Z.*/, "") + "T10:30", mode: "VIDEO", status: "SCHEDULED", interviewerId: emps["Nair"] },
      })
    }
    if (st === "HIRED" || st === "OFFER") {
      await db.interview.create({
        data: { tenantId: acme.id, applicationId: app.id, round: 2, scheduledFor: iso(d(-6)).replace(/T.*/, "") + "T15:00", mode: "ONSITE", status: "COMPLETED", interviewerId: emps["Nair"], rating: 4, feedback: "Excellent problem solving and communication. Recommend.", completedAt: d(-6) },
      })
    }
  }

  // performance
  const reviewEmps = ["Reddy", "Iyer", "Singh", "Das", "Patel", "Menon", "Gupta", "Rao"]
  for (let i = 0; i < reviewEmps.length; i++) {
    const last = reviewEmps[i]
    const done = i < 3
    await db.performanceReview.create({
      data: {
        tenantId: acme.id, employeeId: emps[last], reviewerId: emps["Nair"], cycle: `FY${year}-H2`,
        status: done ? "COMPLETED" : "ACTIVE",
        selfRating: done ? 4 : null, managerRating: done ? [4, 5, 3][i] : null, overallRating: done ? [4, 5, 3][i] : null,
        strengths: done ? "Consistent delivery, strong ownership." : null,
        improvements: done ? "Delegate more; improve documentation habits." : null,
        summary: done ? "Solid half-year overall. Ready for larger scope." : null,
        dueDate: fmt(d(done ? -4 : 12)), completedAt: done ? d(-4) : null,
      },
    })
  }
  const goalDefs = [
    ["Reddy", "Ship design-system v2", 80, "ACTIVE"], ["Reddy", "Reduce p95 latency by 20%", 45, "ACTIVE"],
    ["Iyer", "Migrate billing to new ledger", 60, "ACTIVE"], ["Singh", "Close 40 support tickets/month", 72, "ACTIVE"],
    ["Das", "Launch employee onboarding flow", 95, "ACHIEVED"], ["Patel", "Automate regression suite", 55, "AT_RISK"],
    ["Menon", "Close ₹40L new ARR this quarter", 30, "ACTIVE"], ["Gupta", "Month-end close in 3 days", 40, "ACTIVE"],
    ["Rao", "Research ESS dashboard refresh", 88, "ACHIEVED"], ["Nair", "Hire 4 engineers", 25, "ACTIVE"],
  ] as const
  for (const [last, title, progress, status] of goalDefs) {
    await db.goal.create({
      data: { tenantId: acme.id, employeeId: emps[last], title, description: `Quarterly objective — ${title}`, progress, status, metric: "Completion %", dueDate: fmt(d(30)) },
    })
  }

  // announcements
  const annDefs = [
    { title: "Quarterly town-hall on Friday", body: "Join us at 4 PM in the Atrium for the quarterly business review, roadmap preview and Q&A with the leadership team.", priority: "NORMAL", audience: "ALL", pub: -2 },
    { title: "New group medical policy live", body: "Our upgraded group medical insurance is effective from this month. Sum insured is now ₹7.5L per family. Policy documents are available in the Documents section.", priority: "HIGH", audience: "ALL", pub: -6 },
    { title: "Appraisal cycle opens next week", body: "The FY appraisal cycle opens Monday. Please complete self-reviews before the deadline. Managers will schedule 1:1s automatically.", priority: "HIGH", audience: "ALL", pub: -1 },
    { title: "Engineering offsite — team building", body: "Engineering team offsite confirmed for the last Friday of this month at Nandi Hills. Details from Kavya.", priority: "NORMAL", audience: "DEPARTMENT", dept: "Engineering", pub: -3 },
  ]
  for (const a of annDefs) {
    await db.announcement.create({
      data: { tenantId: acme.id, title: a.title, body: a.body, priority: a.priority, audience: a.audience, departmentId: a.dept ? depts[a.dept] : null, publishedAt: d(a.pub), createdBy: "hr@acme.com" },
    })
  }

  // documents (3 with real files)
  const acmeStore = join(storageRoot, acme.id)
  mkdirSync(acmeStore, { recursive: true })
  const realDocs: Array<[string, string, string]> = [
    ["employee-handbook.txt", "ACME INDUSTRIES — EMPLOYEE HANDBOOK\n\n1. Welcome\n2. Code of conduct\n3. Working hours & leave policy\n4. Benefits\n5. Security & IT policy\n\n(Seeded demo document)", "Employee Handbook"],
    ["leave-policy.txt", "ACME INDUSTRIES — LEAVE POLICY\n\nEarned leave: 15 days\nCasual leave: 12 days\nSick leave: 10 days\nEncashment rules per offer letter.\n\n(Seeded demo document)", "Leave Policy"],
    ["it-security-policy.txt", "ACME INDUSTRIES — IT SECURITY POLICY\n\nPassword hygiene, device policy, VPN usage, incident reporting.\n\n(Seeded demo document)", "IT Security Policy"],
  ]
  for (const [fname, content, name] of realDocs) {
    writeFileSync(join(acmeStore, fname), content, "utf8")
    await db.documentFile.create({
      data: { tenantId: acme.id, name, category: "POLICY", fileName: fname, mimeType: "text/plain", sizeBytes: content.length, accessLevel: "SELF", uploadedBy: "hr@acme.com", issuedOn: fmt(d(-60)) },
    })
  }
  const docDefs = [
    { name: "Offer Letter — Vikram Singh", category: "OFFER_LETTER", emp: "Singh", access: "HR", issued: fmt(d(-510)) },
    { name: "Offer Letter — Ananya Das", category: "OFFER_LETTER", emp: "Das", access: "HR", issued: fmt(d(-300)) },
    { name: "Aadhaar — Vikram Singh", category: "ID_PROOF", emp: "Singh", access: "HR", issued: fmt(d(-510)) },
    { name: "PAN — Ananya Das", category: "ID_PROOF", emp: "Das", access: "HR", issued: fmt(d(-300)) },
    { name: "NDA — All Employees", category: "CONTRACT", access: "ADMIN_ONLY", issued: fmt(d(-700)) },
    { name: "Pending: Pan Card — Dev Patel", category: "ID_PROOF", emp: "Patel", access: "HR", expires: fmt(d(9)) },
  ] as Array<{ name: string; category: string; emp?: string; access: string; issued?: string; expires?: string }>
  for (const doc of docDefs) {
    await db.documentFile.create({
      data: { tenantId: acme.id, name: doc.name, category: doc.category, employeeId: doc.emp ? emps[doc.emp] : null, accessLevel: doc.access, issuedOn: doc.issued, expiresOn: doc.expires, uploadedBy: "hr@acme.com" },
    })
  }

  // notifications (per user)
  const notifDefs = [
    { email: "manager@acme.com", title: "Leave request awaiting approval", body: "Vikram Singh applied for Casual Leave (2 days).", kind: "WARNING" },
    { email: "hr@acme.com", title: "Leave request awaiting approval", body: "Ananya Das applied for Sick Leave (2 days).", kind: "WARNING" },
    { email: "hr@acme.com", title: "Document expiring soon", body: "Pan Card — Dev Patel expires in 9 days.", kind: "WARNING" },
    { email: "owner@acme.com", title: "Payroll draft ready", body: `Payroll for ${monthKey(0)} is drafted and awaiting approval.`, kind: "INFO" },
    { email: "payroll@acme.com", title: "Payroll draft ready", body: `Payroll for ${monthKey(0)} is drafted and awaiting approval.`, kind: "INFO" },
    { email: "recruiter@acme.com", title: "Interviews this week", body: "3 interviews are scheduled for the Senior Frontend Engineer role.", kind: "INFO" },
    { email: "employee@acme.com", title: "Payslip published", body: `Your payslip for ${monthKey(-1)} is available in ESS → Payslips.`, kind: "SUCCESS", read: d(-1) },
    { email: "employee@acme.com", title: "New announcement", body: "Appraisal cycle opens next week.", kind: "INFO", read: d(-1) },
  ]
  for (const n of notifDefs) {
    const u = await db.tenantUser.findFirst({ where: { tenantId: acme.id, email: n.email } })
    if (u) await db.notificationMsg.create({ data: { tenantId: acme.id, tenantUserId: u.id, title: n.title, body: n.body, kind: n.kind, readAt: n.read ?? null, createdAt: d(-2) } })
  }

  // tenant audit log samples
  const taud = [
    ["hr@acme.com", "HR_ADMIN", "employee.created", "Employee", emps["Das"]],
    ["hr@acme.com", "HR_ADMIN", "leave.approved", "LeaveRequest", null],
    ["payroll@acme.com", "PAYROLL_ADMIN", "payroll.processed", "PayrollRun", null],
    ["owner@acme.com", "OWNER", "payroll.approved", "PayrollRun", null],
    ["recruiter@acme.com", "RECRUITER", "candidate.stage_changed", "Application", null],
    ["hr@acme.com", "HR_ADMIN", "announcement.published", "Announcement", null],
  ]
  for (const [email, role, action, et, eid] of taud) {
    await db.tenantAuditLog.create({ data: { tenantId: acme.id, actorEmail: email, actorRole: role, action, entityType: et, entityId: eid, createdAt: d(-Math.floor(rand() * 20)) } })
  }

  // =====================================================================
  // TENANT 2 — Technova Labs (trial, smaller)
  // =====================================================================
  const tech = await db.tenant.create({
    data: { slug: "technova", name: "Technova Labs", status: "TRIALING", ownerName: "Aditi Rao", ownerEmail: "owner@technova.com", provisionedAt: d(-5), createdAt: d(-5), branding: JSON.stringify({ logoText: "Technova Labs", accent: "emerald" }) },
  })
  await db.tenantSetting.create({ data: { tenantId: tech.id, data: JSON.stringify({ workHoursPerDay: 8, weekStart: "MONDAY", workDays: ["MON", "TUE", "WED", "THU", "FRI"], employeeCodePrefix: "TNV" }) } })
  const techSub = await db.subscription.create({
    data: { tenantId: tech.id, planId: plans.PROFESSIONAL, status: "TRIALING", billingCycle: "MONTHLY", startedAt: d(-5), trialEndsAt: d(9) },
  })
  await audit("admin@workzenhr.in", "SUPER_ADMIN", "tenant.created", "Tenant", tech.slug, "technova")
  await audit("admin@workzenhr.in", "SUPER_ADMIN", "subscription.assigned", "Subscription", techSub.id, "technova")

  const techDept = await db.department.create({ data: { tenantId: tech.id, name: "Product", description: "Product and engineering" } })
  for (const t of ["Founder", "Engineer", "Designer"]) await db.designation.create({ data: { tenantId: tech.id, title: t, level: t === "Founder" ? 10 : 4 } })
  const techEmps: Array<{ id: string; gross: number }> = []
  const techDefs = [
    { first: "Aditi", last: "Rao", desig: "Founder", gross: 120000 },
    { first: "Sameer", last: "Jain", desig: "Engineer", gross: 60000 },
    { first: "Lisa", last: "Fernandes", desig: "Designer", gross: 55000 },
    { first: "Omar", last: "Farooq", desig: "Engineer", gross: 52000 },
    { first: "Tara", last: "Shetty", desig: "Engineer", gross: 48000 },
  ]
  let tcode = 1
  for (const e of techDefs) {
    const desig = await db.designation.findFirst({ where: { tenantId: tech.id, title: e.desig } })
    const row = await db.employee.create({
      data: { tenantId: tech.id, employeeCode: `TNV-E${tcode++}`, firstName: e.first, lastName: e.last, email: `${e.first.toLowerCase()}@technova.com`, joiningDate: fmt(d(-90 - tcode * 10)), employmentStatus: "ACTIVE", departmentId: techDept.id, designationId: desig?.id },
    })
    techEmps.push({ id: row.id, gross: e.gross })
  }
  await db.tenantUser.create({ data: { tenantId: tech.id, email: "owner@technova.com", name: "Aditi Rao", passwordHash: hashPassword("Technova@123"), role: "OWNER", status: "ACTIVE", employeeId: techEmps[0].id } })
  await db.tenantUser.create({ data: { tenantId: tech.id, email: "hr@technova.com", name: "Sameer Jain", passwordHash: hashPassword("Technova@123"), role: "HR_ADMIN", status: "ACTIVE", employeeId: techEmps[1].id } })
  await db.tenantUser.create({ data: { tenantId: tech.id, email: "employee@technova.com", name: "Tara Shetty", passwordHash: hashPassword("Technova@123"), role: "EMPLOYEE", status: "ACTIVE", employeeId: techEmps[4].id } })

  for (const def of statutoryRulesEffectiveOn(fmt(today))) {
    await db.payrollRule.create({ data: { tenantId: tech.id, key: def.key, name: def.key, category: "STATUTORY", config: JSON.stringify(def.config), version: 1, effectiveFrom: def.effectiveFrom, isActive: true } })
  }
  const techLT = await db.leaveType.create({ data: { tenantId: tech.id, code: "CL", name: "Casual Leave", annualDays: 12, paid: true } })
  await db.leaveType.create({ data: { tenantId: tech.id, code: "SL", name: "Sick Leave", annualDays: 10, paid: true } })
  for (const te of techEmps) await db.leaveBalance.create({ data: { tenantId: tech.id, employeeId: te.id, leaveTypeId: techLT.id, year, entitled: 12, used: 0 } })
  for (let off = -7; off <= 0; off++) {
    const dt = d(off)
    if (isWeekend(dt)) continue
    for (const te of techEmps) {
      const r = rand()
      await db.attendanceRecord.create({
        data: { tenantId: tech.id, employeeId: te.id, date: fmt(dt), status: r < 0.1 ? "LEAVE" : "PRESENT", checkInAt: r < 0.1 ? null : "09:0" + Math.floor(rand() * 9), checkOutAt: off < 0 ? "18:05" : null },
      })
    }
  }
  await db.leaveRequest.create({ data: { tenantId: tech.id, employeeId: techEmps[4].id, leaveTypeId: techLT.id, startDate: fmt(d(3)), endDate: fmt(d(3)), days: 1, status: "PENDING", reason: "Doctor appointment" } })
  await db.holiday.create({ data: { tenantId: tech.id, name: "Independence Day", date: `${year}-08-15`, type: "PUBLIC" } })
  await db.announcement.create({ data: { tenantId: tech.id, title: "Welcome to Technova on WorkZenHR", body: "Your workspace is ready. Invite your team and complete company setup.", priority: "NORMAL", audience: "ALL", publishedAt: d(-5), createdBy: "owner@technova.com" } })

  // =====================================================================
  // TENANT 3 — Northwind Trading (suspended, past-due billing)
  // =====================================================================
  const nw = await db.tenant.create({
    data: { slug: "northwind", name: "Northwind Trading Co.", status: "SUSPENDED", ownerName: "Daniel D'Souza", ownerEmail: "owner@northwind.com", provisionedAt: d(-420), createdAt: d(-420) },
  })
  const nwSub = await db.subscription.create({ data: { tenantId: nw.id, planId: plans.BUSINESS, status: "PAST_DUE", billingCycle: "ANNUAL", startedAt: d(-415), renewsAt: d(-12) } })
  await db.payment.create({ data: { tenantId: nw.id, subscriptionId: nwSub.id, invoiceNumber: "INV-2025-0900", amount: 179 * 2 * 12, status: "PAID", provider: "RAZORPAY", description: "Business plan — annual (2 seats)", paidAt: d(-410) } })
  await db.payment.create({ data: { tenantId: nw.id, subscriptionId: nwSub.id, invoiceNumber: "INV-2025-0903", amount: 179 * 2 * 12, status: "FAILED", provider: "RAZORPAY", description: "Business plan — annual renewal", failureReason: "Card declined — insufficient funds", createdAt: d(-12) } })
  await db.tenantUser.create({ data: { tenantId: nw.id, email: "owner@northwind.com", name: "Daniel D'Souza", passwordHash: hashPassword("Northwind@123"), role: "OWNER", status: "ACTIVE" } })
  const nwDept = await db.department.create({ data: { tenantId: nw.id, name: "General" } })
  await db.employee.create({ data: { tenantId: nw.id, employeeCode: "NW-E001", firstName: "Daniel", lastName: "D'Souza", email: "owner@northwind.com", joiningDate: fmt(d(-420)), departmentId: nwDept.id } })
  await db.employee.create({ data: { tenantId: nw.id, employeeCode: "NW-E002", firstName: "Maria", lastName: "Lobo", email: "maria@northwind.com", joiningDate: fmt(d(-380)), departmentId: nwDept.id } })
  await audit("admin@workzenhr.in", "SUPER_ADMIN", "tenant.suspended", "Tenant", nw.slug, "northwind")
  await audit("finance@workzenhr.in", "FINANCE", "payment.failed", "Payment", "INV-2025-0103", "northwind")

  console.log("Seed complete.")
  console.log("Platform admin:   admin@workzenhr.in / SuperAdmin@123")
  console.log("Tenant (Acme):    owner@acme.com | hr@acme.com | payroll@acme.com | recruiter@acme.com | employee@acme.com | manager@acme.com — password: Acme@123")
  console.log("Tenant (Technova): owner@technova.com — password: Technova@123")
}

main()
  .catch((e) => { console.error(e); process.exit(1) })
  .finally(() => db.$disconnect())
