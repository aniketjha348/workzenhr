// Company-level payroll reviewer configuration stored in TenantSetting.data JSON.
// Reviewers are visibility/review principals only; server role checks remain authoritative.
import { db } from "@/lib/db"
import { ApiError } from "@/lib/server/api"
import { readJson } from "@/lib/server/json"

export type ReviewerType = "INTERNAL_ACCOUNTANT" | "FINANCE_CONTROLLER" | "EXTERNAL_CA"

export interface PayrollReviewer {
  email: string
  name: string
  type: ReviewerType
  active: boolean
}

const KEY = "payrollReviewers"

export async function getReviewers(tenantId: string): Promise<PayrollReviewer[]> {
  const setting = await db.tenantSetting.findUnique({ where: { tenantId } })
  const data = readJson<Record<string, unknown>>(setting?.data || "{}", {})
  const raw = data[KEY]
  if (!Array.isArray(raw)) return []
  return raw.filter((r): r is PayrollReviewer => {
    const row = r as Partial<PayrollReviewer>
    return Boolean(row.email && row.name && row.type && row.active !== false)
  })
}

export async function setReviewers(tenantId: string, reviewers: PayrollReviewer[]) {
  const setting = await db.tenantSetting.findUnique({ where: { tenantId } })
  const data = readJson<Record<string, unknown>>(setting?.data || "{}", {})
  data[KEY] = reviewers
  const payload = JSON.stringify(data)
  if (setting) {
    await db.tenantSetting.updateMany({ where: { tenantId }, data: { data: payload } })
  } else {
    await db.tenantSetting.create({ data: { tenantId, data: payload } })
  }
  return reviewers
}

export function assertReviewerEmail(reviewers: PayrollReviewer[], email: string) {
  const reviewer = reviewers.find((r) => r.active && r.email.toLowerCase() === email.toLowerCase())
  if (!reviewer) throw new ApiError(403, "Not a configured payroll reviewer", "NOT_REVIEWER")
  return reviewer
}
