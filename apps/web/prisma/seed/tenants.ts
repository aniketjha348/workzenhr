// Idempotent reseed cleanup and the platform audit helper.
import { db } from "./helpers"

export async function cleanPreviousData() {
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
  await db.otpCode.deleteMany()
  await db.paymentOrder.deleteMany()
  await db.tenant.deleteMany()
}

export const audit = (actorEmail: string, actorRole: string, action: string, entityType?: string, entityId?: string, tenantSlug?: string) =>
    db.platformAuditLog.create({ data: { actorEmail, actorRole, action, entityType, entityId, tenantSlug } })
