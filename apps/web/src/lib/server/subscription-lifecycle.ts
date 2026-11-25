// ---------------------------------------------------------------------------
// Subscription lifecycle — trials expire, renewals come due, grace runs out.
//
// There is no separate scheduler in this deployment, so the lifecycle is
// enforced lazily on every tenant request (reconcileSubscription) and swept
// globally by the protected maintenance endpoint (sweepSubscriptions), which an
// external cron / ECS scheduled task should call. Both paths are idempotent.
// ---------------------------------------------------------------------------
import { platformDb } from "@/lib/db"

/** Days after the due date before the workspace is suspended. */
export const PAST_DUE_GRACE_DAYS = 30
/** Days of read-only grace *inside* a trial before it is considered unpaid. */
export const TRIAL_GRACE_DAYS = 0

const DAY_MS = 86_400_000

export type ReconcileResult = {
  subscriptionId: string
  status: string
  tenantStatus: string
  changed: boolean
}

function addDays(date: Date, days: number): Date {
  return new Date(date.getTime() + days * DAY_MS)
}

/**
 * Applies due state transitions for one tenant. Read-mostly: it only writes
 * when a transition is actually due, so it is cheap to call per request.
 */
export async function reconcileSubscription(tenantId: string): Promise<ReconcileResult | null> {
  const sub = await platformDb.subscription.findUnique({
    where: { tenantId },
    include: { tenant: { select: { id: true, status: true } } },
  })
  if (!sub) return null

  const now = new Date()
  const tenantStatus = sub.tenant.status

  // 1. Tenant-subscription cancellation that has reached the end of the paid period.
  if (sub.status === "ACTIVE" && sub.cancelledAt && sub.renewsAt && sub.renewsAt <= now) {
    await platformDb.subscription.update({ where: { id: sub.id }, data: { status: "CANCELLED" } })
    return { subscriptionId: sub.id, status: "CANCELLED", tenantStatus, changed: true }
  }

  // 2. Paid period elapsed without a renewal payment → past due.
  if (sub.status === "ACTIVE" && sub.renewsAt && sub.renewsAt <= now) {
    await platformDb.subscription.update({
      where: { id: sub.id },
      data: { status: "PAST_DUE", pastDueSince: sub.renewsAt },
    })
    return { subscriptionId: sub.id, status: "PAST_DUE", tenantStatus, changed: true }
  }

  // 3. Trial elapsed → past due (paid modules are already locked by gating).
  if (sub.status === "TRIALING" && sub.trialEndsAt && sub.trialEndsAt <= addDays(now, -TRIAL_GRACE_DAYS)) {
    await platformDb.subscription.update({
      where: { id: sub.id },
      data: { status: "PAST_DUE", pastDueSince: sub.trialEndsAt },
    })
    return { subscriptionId: sub.id, status: "PAST_DUE", tenantStatus, changed: true }
  }

  // 4. Grace exhausted → suspend the workspace and kill its sessions.
  if (
    (sub.status === "PAST_DUE" || sub.status === "CANCELLED") &&
    sub.pastDueSince &&
    sub.pastDueSince <= addDays(now, -PAST_DUE_GRACE_DAYS) &&
    tenantStatus !== "SUSPENDED" &&
    tenantStatus !== "DELETED"
  ) {
    await platformDb.$transaction(async (tx) => {
      await tx.tenant.update({ where: { id: tenantId }, data: { status: "SUSPENDED" } })
      const users = await tx.tenantUser.findMany({ where: { tenantId }, select: { id: true } })
      if (users.length) {
        await tx.authSession.deleteMany({ where: { tenantUserId: { in: users.map((u) => u.id) } } })
      }
      await tx.tenantAuditLog.create({
        data: {
          tenantId,
          actorEmail: "system@workzenhr.in",
          actorRole: "SYSTEM",
          action: "subscription.suspended_nonpayment",
          entityType: "Subscription",
          entityId: sub.id,
        },
      })
    })
    return { subscriptionId: sub.id, status: sub.status, tenantStatus: "SUSPENDED", changed: true }
  }

  return { subscriptionId: sub.id, status: sub.status, tenantStatus, changed: false }
}

/** Global sweep for the maintenance endpoint. */
export async function sweepSubscriptions(): Promise<{ checked: number; changed: number }> {
  const subs = await platformDb.subscription.findMany({
    where: { status: { in: ["TRIALING", "ACTIVE", "PAST_DUE", "CANCELLED"] } },
    select: { tenantId: true },
    take: 5000,
  })
  let changed = 0
  for (const sub of subs) {
    const result = await reconcileSubscription(sub.tenantId)
    if (result?.changed) changed++
  }
  return { checked: subs.length, changed }
}

/** Extend a subscription by one paid period from the later of now / current end. */
export function nextRenewalDate(base: Date | null, cycle: "MONTHLY" | "ANNUAL", now = new Date()): Date {
  const from = base && base > now ? base : now
  const months = cycle === "ANNUAL" ? 12 : 1
  const next = new Date(Date.UTC(from.getUTCFullYear(), from.getUTCMonth() + months, 1))
  const lastDay = new Date(Date.UTC(next.getUTCFullYear(), next.getUTCMonth() + 1, 0)).getUTCDate()
  next.setUTCDate(Math.min(from.getUTCDate(), lastDay))
  return next
}
