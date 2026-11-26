// Distributed fixed-window rate limiter. Redis is required in production;
// the in-memory bucket is only a local-development fallback.
import { getRedisClient, isRedisReady, waitForRedisReady } from "./redis"

interface RateBucket {
  tokens: number
  lastRefill: number
}

const memoryStore = new Map<string, RateBucket>()

// Emitted once per process: the in-memory limiter is a dev-only fallback and
// must never be mistaken for distributed protection.
let fallbackWarned = false
function warnFallbackOnce() {
  if (fallbackWarned) return
  fallbackWarned = true
  console.warn(
    "[rate-limit] Redis unavailable — using the per-process memory bucket. " +
      "Production fails closed instead of falling back.",
  )
}
setInterval(() => {
  const cutoff = Date.now() - 10 * 60 * 1000
  for (const [key, bucket] of memoryStore) {
    if (bucket.lastRefill < cutoff) memoryStore.delete(key)
  }
}, 120_000).unref?.()

export interface RateLimitResult {
  success: boolean
  remaining: number
  resetInSeconds: number
  limit: number
}

export async function checkRateLimit(key: string, limit: number, windowSeconds: number): Promise<RateLimitResult> {
  const client = getRedisClient()
  const ready = client ? (isRedisReady() || await waitForRedisReady(1500)) : false
  if (ready && client) {
    try {
      const [count, ttl] = await client.eval(
        `local current = redis.call("INCR", KEYS[1])
         if current == 1 then redis.call("EXPIRE", KEYS[1], ARGV[2]) end
         local remaining = redis.call("TTL", KEYS[1])
         return {current, remaining}`,
        1,
        `rate:${key}`,
        String(limit),
        String(windowSeconds),
      ) as [number, number]
      const current = Number(count)
      const resetInSeconds = Math.max(1, Number(ttl))
      return { success: current <= limit, remaining: Math.max(0, limit - current), resetInSeconds, limit }
    } catch (error) {
      console.error("[rate-limit] Redis failure", error)
    }
  }

  if (process.env.NODE_ENV === "production") {
    return { success: false, remaining: 0, resetInSeconds: windowSeconds, limit }
  }

  const now = Date.now()
  const windowMs = windowSeconds * 1000
  let bucket = memoryStore.get(key)
  if (!bucket) {
    bucket = { tokens: limit - 1, lastRefill: now }
    memoryStore.set(key, bucket)
    // EXPLICIT: without Redis the limiter is per-process only. Shout about it so
    // an outage does not silently disable brute-force protection.
    warnFallbackOnce()
    return { success: true, remaining: limit - 1, resetInSeconds: windowSeconds, limit }
  }
  const elapsed = now - bucket.lastRefill
  if (elapsed >= windowMs) {
    bucket.tokens = limit - 1
    bucket.lastRefill = now
    return { success: true, remaining: limit - 1, resetInSeconds: windowSeconds, limit }
  }
  if (bucket.tokens > 0) {
    bucket.tokens--
    return { success: true, remaining: bucket.tokens, resetInSeconds: Math.ceil((windowMs - elapsed) / 1000), limit }
  }
  return { success: false, remaining: 0, resetInSeconds: Math.ceil((windowMs - elapsed) / 1000), limit }
}

export async function clearRateLimit(key: string): Promise<void> {
  memoryStore.delete(key)
  const client = getRedisClient()
  if (isRedisReady() && client) await client.del(`rate:${key}`).catch(() => undefined)
}
