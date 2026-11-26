// ---------------------------------------------------------------------------
// Tenant provisioning — idempotent, transactional.
// Used by BOTH self-signup (marketing site) and platform admin tenant create.
// ---------------------------------------------------------------------------
import { randomUUID } from "node:crypto"
import { platformDb } from "@/lib/db"
import { hashPassword } from "./passwords"
import { ApiError } from "./api"
import { statutoryRulesEffectiveOn } from "@/lib/statutory-defaults"
import { localNow } from "@/lib/time-ist"
import { deleteCache } from "./redis"

const RESERVED_SLUGS = new Set(["www", "admin", "api", "app", "platform", "support", "mail", "blog", "status", "docs", "help", "auth", "cdn", "assets", "static", "demo", "test", "root", "workzenhr"])

export function slugify(input: string): string {
  return input.toLowerCase().trim().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 30)
}

export function validateSlug(slug: string): string | null {
  if (!/^[a-z0-9][a-z0-9-]{1,29}$/.test(slug)) return "Slug must be 2–30 chars, lowercase letters, numbers and hyphens, starting with a letter or number."
  if (/--/.test(slug)) return "Slug cannot contain consecutive hyphens."
  if (RESERVED_SLUGS.has(slug)) return `"${slug}" is a reserved subdomain.`
  return null
}

export async function isSlugAvailable(slug: string): Promise<boolean> {
  const normalized = slug.toLowerCase().trim()
  const existing = await platformDb.tenant.findFirst({ where: { slug: normalized, deletedAt: null }, select: { id: true } })
  return !existing
}

export interface ProvisionInput {
  name: string
  slug: string
  ownerName: string
  ownerEmail: string
  ownerPhone?: string
  companySize?: string
  industry?: string
  primaryFocus?: string
  password: string
  planCode: string
  billingCycle?: "MONTHLY" | "ANNUAL"
  trial?: boolean
}

export interface ProvisionResult {
  tenantId: string
  slug: string
  status: string
}


/**
 * Provisions a tenant atomically. Safe to retry: slug uniqueness is the
 * idempotency key; a duplicate slug aborts the whole transaction.
 */
export async function provisionTenant(input: ProvisionInput): Promise<ProvisionResult> {
  const slugError = validateSlug(input.slug)
  if (slugError) throw new ApiError(422, slugError, "INVALID_SLUG")
  const plan = await platformDb.plan.findUnique({ where: { code: input.planCode } })
  if (!plan || !plan.isActive) throw new ApiError(422, "Selected plan is not available", "INVALID_PLAN")

  const hashed = hashPassword(input.password)
  const tenantId = randomUUID()

  try {
    const result = await platformDb.$transaction(async (tx) => {
      // duplicate check inside the transaction (second line of defense)
      const dupe = await tx.tenant.findUnique({ where: { slug: input.slug } })
      if (dupe) throw new ApiError(409, `Subdomain "${input.slug}" is already taken`, "SLUG_TAKEN")

      // Paid plans start in a real, expiring trial; the free plan is active
      // immediately. Platform-created tenants may skip the trial explicitly.
      const trial = input.trial !== false && plan.trialDays > 0
      const leadMetadata = {
        ownerPhone: input.ownerPhone || null,
        companySize: input.companySize || "1-15",
        industry: input.industry || "General",
        primaryFocus: input.primaryFocus || "All-in-One HRMS",
        leadStatus: "NEW_TRIAL",
        onboardingSource: "LANDING_PAGE_START_FREE",
        onboardingDate: new Date().toISOString(),
      }
      const tenant = await tx.tenant.create({
        data: {
          id: tenantId,
          slug: input.slug,
          name: input.name,
          ownerName: input.ownerName,
          ownerEmail: input.ownerEmail.toLowerCase(),
          status: trial ? "TRIALING" : "ACTIVE",
          branding: JSON.stringify({ logoText: input.name, accent: "emerald" }),
          settings: JSON.stringify(leadMetadata),
        },
      })

      await tx.tenantSetting.create({
        data: {
          tenantId: tenant.id,
          data: JSON.stringify({
            workHoursPerDay: 8,
            weekStart: "MONDAY",
            workDays: ["MON", "TUE", "WED", "THU", "FRI"],
            fiscalYearStart: "APRIL",
            employeeCodePrefix: input.slug.toUpperCase().slice(0, 6).replace(/-/g, ""),
            contactPhone: input.ownerPhone || null,
            industry: input.industry || "General",
            companySize: input.companySize || "1-15",
          }),
        },
      })

      const trialEndsAt = trial ? new Date(Date.now() + plan.trialDays * 86400000) : null
      await tx.subscription.create({
        data: {
          tenantId: tenant.id, planId: plan.id,
          status: trial ? "TRIALING" : "ACTIVE", billingCycle: input.billingCycle || "MONTHLY",
          trialEndsAt, renewsAt: null,
        },
      })

      await tx.tenantUser.create({
        data: {
          tenantId: tenant.id, email: input.ownerEmail.toLowerCase(), name: input.ownerName,
          passwordHash: hashed, role: "OWNER", status: "ACTIVE",
        },
      })

      // seed workspace defaults so the org is usable immediately
      for (const lt of [
        { code: "EL", name: "Earned / Privileged Leave", annualDays: 15, paid: true },
        { code: "CL", name: "Casual Leave", annualDays: 12, paid: true },
        { code: "SL", name: "Sick Leave", annualDays: 10, paid: true },
        { code: "LWP", name: "Leave Without Pay", annualDays: 0, paid: false },
      ]) {
        await tx.leaveType.create({ data: { tenantId: tenant.id, ...lt } })
      }
      for (const s of [
        { name: "General (9–6)", startTime: "09:00", endTime: "18:00", breakMinutes: 45, graceMinutes: 15 },
      ]) {
        await tx.shift.create({ data: { tenantId: tenant.id, ...s } })
      }
      // statutory defaults — versioned + effective-dated (shared source of truth
      // with the seed; FY set effective today)
      const todayISO = localNow(tenant.timezone).date
      for (const def of statutoryRulesEffectiveOn(todayISO)) {
        await tx.payrollRule.create({ data: { tenantId: tenant.id, key: def.key, name: def.name, category: "STATUTORY", config: JSON.stringify(def.config), version: 1, effectiveFrom: def.effectiveFrom, isActive: true } })
      }
      await tx.announcement.create({
        data: { tenantId: tenant.id, title: `Welcome to ${input.name} on WorkZenHR`, body: "Your workspace is ready. Complete company setup, invite your HR team and employees to get started.", priority: "NORMAL", audience: "ALL", publishedAt: new Date(), createdBy: input.ownerEmail.toLowerCase() },
      })
      await tx.tenantAuditLog.create({ data: { tenantId: tenant.id, actorEmail: input.ownerEmail.toLowerCase(), actorRole: "OWNER", action: "workspace.provisioned", entityType: "Tenant", entityId: tenant.id } })
      return tenant
    })
    await deleteCache(`slug_lookup:${result.slug.toLowerCase()}`)
    return { tenantId: result.id, slug: result.slug, status: result.status }
  } catch (e) {
    if (e instanceof ApiError) throw e
    // P2002 = unique constraint (slug raced) — surface as friendly conflict
    if ((e as { code?: string }).code === "P2002") throw new ApiError(409, `Subdomain "${input.slug}" is already taken`, "SLUG_TAKEN")
    throw e
  }
}
