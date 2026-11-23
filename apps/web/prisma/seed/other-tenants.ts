// Tenants 2 and 3: Technova Labs (trial) and Northwind Trading (suspended).
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"
import { hashPassword } from "../../src/lib/server/passwords"
import { statutoryRulesEffectiveOn } from "../../src/lib/statutory-defaults"

export async function seedOtherTenants(plans: Record<string, string>, audit: (actorEmail: string, actorRole: string, action: string, entityType?: string, entityId?: string, tenantSlug?: string) => Promise<unknown>) {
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
  const year = today.getFullYear()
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
}
