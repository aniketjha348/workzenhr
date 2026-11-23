// ---------------------------------------------------------------------------
// High-Performance In-Memory Sliding-Window Rate Limiter
// Prevents brute-force, credential stuffing, and OTP / SMS bombing attacks.
// ---------------------------------------------------------------------------

interface RateBucket {
  tokens: number
  lastRefill: number
}

const memoryStore = new Map<string, RateBucket>()

// Garbage collect stale rate-limit buckets every 2 minutes
setInterval(() => {
  const now = Date.now()
  const maxAge = 10 * 60 * 1000 // 10 minutes
  for (const [key, bucket] of memoryStore.entries()) {
    if (now - bucket.lastRefill > maxAge) {
      memoryStore.delete(key)
    }
  }
}, 120000).unref?.()

export interface RateLimitResult {
  success: boolean
  remaining: number
  resetInSeconds: number
  limit: number
}

/**
 * Enforces rate limits using a sliding window algorithm.
 *
 * @param key Unique identifier (e.g. `login:${ip}` or `otp:${phone}`)
 * @param limit Maximum allowed requests within the window
 * @param windowSeconds Time window in seconds
 */
export function checkRateLimit(
  key: string,
  limit: number,
  windowSeconds: number
): RateLimitResult {
  const now = Date.now()
  const windowMs = windowSeconds * 1000
  let bucket = memoryStore.get(key)

  if (!bucket) {
    bucket = { tokens: limit - 1, lastRefill: now }
    memoryStore.set(key, bucket)
    return {
      success: true,
      remaining: limit - 1,
      resetInSeconds: windowSeconds,
      limit,
    }
  }

  // Refill tokens based on elapsed time
  const elapsed = now - bucket.lastRefill
  if (elapsed >= windowMs) {
    bucket.tokens = limit - 1
    bucket.lastRefill = now
    return {
      success: true,
      remaining: limit - 1,
      resetInSeconds: windowSeconds,
      limit,
    }
  }

  if (bucket.tokens > 0) {
    bucket.tokens -= 1
    return {
      success: true,
      remaining: bucket.tokens,
      resetInSeconds: Math.ceil((windowMs - elapsed) / 1000),
      limit,
    }
  }

  // Rate limit exceeded
  const resetInSeconds = Math.ceil((windowMs - elapsed) / 1000)
  return {
    success: false,
    remaining: 0,
    resetInSeconds,
    limit,
  }
}
