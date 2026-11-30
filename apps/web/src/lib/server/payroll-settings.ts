// Tenant-level payroll configuration stored in TenantSetting.data JSON.
import { db } from "@/lib/db"
import { readJson } from "@/lib/server/json"
import type { ProrationBasis } from "@/lib/payroll-engine/formula"

export interface PayrollSettings {
  prorationBasis: ProrationBasis
}

const DEFAULT_SETTINGS: PayrollSettings = { prorationBasis: "CALENDAR_DAYS" }

export async function getPayrollSettings(tenantId: string): Promise<PayrollSettings> {
  const row = await db.tenantSetting.findUnique({ where: { tenantId }, select: { data: true } })
  const data = readJson<Record<string, unknown>>(row?.data || "{}", {})
  const basis = data.prorationBasis
  return {
    prorationBasis: basis === "FIXED_30" ? "FIXED_30" : DEFAULT_SETTINGS.prorationBasis,
  }
}

export async function setPayrollSettings(tenantId: string, settings: PayrollSettings) {
  const row = await db.tenantSetting.findUnique({ where: { tenantId }, select: { data: true } })
  const data = readJson<Record<string, unknown>>(row?.data || "{}", {})
  data.prorationBasis = settings.prorationBasis
  const payload = JSON.stringify(data)
  if (row) await db.tenantSetting.updateMany({ where: { tenantId }, data: { data: payload } })
  else await db.tenantSetting.create({ data: { tenantId, data: payload } })
  return settings
}
