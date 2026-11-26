// Runtime consumption of the platform's GlobalSetting row. The settings API
// only stores these values; this module is where they are actually enforced.
import { platformDb as db } from "@/lib/db"

export interface RuntimeGlobalSettings {
  maintenanceMode: boolean
  featureFlags: Record<string, boolean>
}

const DEFAULTS: RuntimeGlobalSettings = { maintenanceMode: false, featureFlags: {} }

/**
 * Robust read of the singleton GlobalSetting row. A missing row or malformed
 * JSON falls back to defaults (maintenance off, no flags off) so a broken
 * settings document can never lock every tenant out.
 */
export async function getGlobalSettings(): Promise<RuntimeGlobalSettings> {
  try {
    const row = await db.globalSetting.findUnique({ where: { id: "global" } })
    if (!row) return DEFAULTS
    const data = JSON.parse(row.data) as Partial<RuntimeGlobalSettings> | null
    return {
      maintenanceMode: data?.maintenanceMode === true,
      featureFlags: data?.featureFlags && typeof data.featureFlags === "object" ? (data.featureFlags as Record<string, boolean>) : {},
    }
  } catch {
    return DEFAULTS
  }
}

/** Platform feature flags that act as kill switches for paid modules. */
const FLAG_MODULE: Record<string, string> = {
  recruitment: "recruitment",
  performance: "performance",
  payrollIndia: "payroll",
}

/** Core-surface nav keys that can be switched off platform-wide. */
const FLAG_NAV_KEYS = ["ess", "documents"] as const

/** Module keys disabled platform-wide by feature flags (fail open on unknown flags). */
export function disabledModuleKeys(flags: Record<string, boolean>): Set<string> {
  const out = new Set<string>()
  for (const [flag, moduleKey] of Object.entries(FLAG_MODULE)) {
    if (flags[flag] === false) out.add(moduleKey)
  }
  return out
}

/** Nav keys disabled platform-wide by feature flags. */
export function disabledNavKeys(flags: Record<string, boolean>): Set<string> {
  const out = new Set<string>()
  for (const key of FLAG_NAV_KEYS) {
    if (flags[key] === false) out.add(key)
  }
  return out
}
