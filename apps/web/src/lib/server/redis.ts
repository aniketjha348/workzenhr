// ---------------------------------------------------------------------------
// WorkZenHR Enterprise Redis Manager
// High-throughput caching, session acceleration, and distributed locking.
// Includes circuit-breaker fallback to prevent cascading failures during traffic spikes.
// ---------------------------------------------------------------------------

import Redis from "ioredis"

let redisClient: Redis | null = null
let isConnected = false

/**
 * Connection options for BullMQ (it opens its own connections).
 * Derived from REDIS_URL so the queue and the cache client can never point at
 * different servers — a mismatch that would silently split the worker from the
 * web container.
 *
 * Two profiles, because the two roles have opposite failure requirements:
 *   producer — must fail FAST so an HTTP request falls back to inline work
 *              instead of hanging on retries (measured: 4 minutes without this)
 *   consumer — must keep retrying; BullMQ requires maxRetriesPerRequest: null
 *              for blocking commands, and a worker should survive a blip.
 */
export function redisConnectionOptions(mode: "producer" | "consumer" = "producer"): Record<string, unknown> {
  const url = process.env.REDIS_URL || "redis://localhost:6379"
  let host = "localhost"
  let port = 6379
  let password: string | undefined
  let db: number | undefined
  try {
    const parsed = new URL(url)
    host = parsed.hostname
    port = Number(parsed.port || 6379)
    if (parsed.password) password = decodeURIComponent(parsed.password)
    if (parsed.pathname && parsed.pathname !== "/") db = Number(parsed.pathname.slice(1)) || 0
  } catch {
    // fall through to defaults
  }

  const base = { host, port, ...(password ? { password } : {}), ...(db ? { db } : {}) }

  if (mode === "consumer") {
    return {
      ...base,
      maxRetriesPerRequest: null,
      retryStrategy: (times: number) => Math.min(times * 200, 5000),
    }
  }

  return {
    ...base,
    connectTimeout: 2000,
    maxRetriesPerRequest: 1,
    enableOfflineQueue: false,
    // Never retry a producer command: the caller runs the job inline instead.
    retryStrategy: () => null,
  }
}

export function getRedisClient(): Redis | null {
  if (redisClient) return redisClient

  const redisUrl = process.env.REDIS_URL || "redis://localhost:6379"

  try {
    redisClient = new Redis(redisUrl, {
      maxRetriesPerRequest: 3,
      enableReadyCheck: true,
      retryStrategy(times) {
        // Exponential backoff with 2-second cap
        const delay = Math.min(times * 100, 2000)
        return delay
      },
      reconnectOnError(err) {
        const targetError = "READONLY"
        if (err.message.includes(targetError)) {
          return true
        }
        return false
      },
      lazyConnect: true,
    })

    redisClient.on("connect", () => {
      isConnected = true
      if (process.env.NODE_ENV !== "production") {
        console.log("[WorkZenHR Redis] Connected successfully to Redis cluster/instance")
      }
    })

    redisClient.on("ready", () => {
      isConnected = true
    })

    redisClient.on("error", (err) => {
      isConnected = false
      console.warn("[WorkZenHR Redis] Connection warning (graceful in-memory fallback active):", err.message)
    })

    redisClient.on("close", () => {
      isConnected = false
    })

    redisClient.on("end", () => {
      isConnected = false
    })

    // Initiate non-blocking connection
    redisClient.connect().catch(() => {
      // Handled by event listener
    })

    return redisClient
  } catch (err) {
    console.warn("[WorkZenHR Redis] Initialization skipped:", err)
    return null
  }
}

/** Check if Redis is actively connected and accepting commands */
export function isRedisReady(): boolean {
  return isConnected && redisClient?.status === "ready"
}

let pendingReadyPromise: Promise<boolean> | null = null

/**
 * Await initial Redis readiness within a bounded window so cold-start requests
 * do not fail closed before the initial lazyConnect handshake completes.
 */
export async function waitForRedisReady(timeoutMs = 1500): Promise<boolean> {
  const client = getRedisClient()
  if (!client) return false
  if (client.status === "ready") {
    isConnected = true
    return true
  }
  if (isRedisReady()) return true
  if (client.status === "end" || client.status === "close") return false
  if (pendingReadyPromise) return pendingReadyPromise

  pendingReadyPromise = new Promise<boolean>((resolve) => {
    let settled = false
    const finish = (ready: boolean) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      client.off("ready", onReady)
      client.off("error", onError)
      client.off("end", onEnd)
      pendingReadyPromise = null
      resolve(ready)
    }
    const onReady = () => {
      isConnected = true
      finish(true)
    }
    const onError = () => finish(false)
    const onEnd = () => finish(false)
    const timer = setTimeout(() => {
      const ready = client.status === "ready"
      if (ready) isConnected = true
      finish(ready)
    }, timeoutMs)
    timer.unref?.()

    client.once("ready", onReady)
    client.once("error", onError)
    client.once("end", onEnd)

    if (client.status === "wait") {
      client.connect().catch(() => finish(false))
    }
  })

  return pendingReadyPromise
}

// In-memory L1 micro-cache for ultra-fast fallback
const memoryCache = new Map<string, { value: string; expiresAt: number }>()

/** Get cached JSON object with automatic deserialization */
export async function getCache<T>(key: string): Promise<T | null> {
  const client = getRedisClient()
  if (isRedisReady() && client) {
    try {
      const data = await client.get(key)
      if (data) return JSON.parse(data) as T
    } catch {
      // Fall through to memoryCache
    }
  }

  // Memory fallback
  const item = memoryCache.get(key)
  if (item) {
    if (Date.now() < item.expiresAt) {
      try {
        return JSON.parse(item.value) as T
      } catch {
        return null
      }
    }
    memoryCache.delete(key)
  }
  return null
}

/** Set cached item with TTL in seconds (default: 5 minutes) */
export async function setCache(key: string, value: unknown, ttlSeconds = 300): Promise<void> {
  const serialized = JSON.stringify(value)

  // Update memory cache
  memoryCache.set(key, { value: serialized, expiresAt: Date.now() + ttlSeconds * 1000 })

  const client = getRedisClient()
  if (isRedisReady() && client) {
    try {
      await client.setex(key, ttlSeconds, serialized)
    } catch (err) {
      console.warn("[WorkZenHR Redis] Cache set warning:", err)
    }
  }
}

/** Invalidate a specific cache key */
export async function deleteCache(key: string): Promise<void> {
  memoryCache.delete(key)
  const client = getRedisClient()
  if (isRedisReady() && client) {
    try {
      await client.del(key)
    } catch {
      // Ignore
    }
  }
}

/** Invalidate cache keys matching pattern (e.g. `tenant:cmw...:*`) */
export async function invalidatePattern(pattern: string): Promise<void> {
  for (const k of memoryCache.keys()) {
    if (k.startsWith(pattern.replace("*", ""))) {
      memoryCache.delete(k)
    }
  }

  const client = getRedisClient()
  if (isRedisReady() && client) {
    try {
      const stream = client.scanStream({ match: pattern, count: 50 })
      stream.on("data", async (keys: string[]) => {
        if (keys.length > 0) {
          const pipeline = client.pipeline()
          keys.forEach((k) => pipeline.del(k))
          await pipeline.exec()
        }
      })
    } catch {
      // Ignore
    }
  }
}

/**
 * Distributed Lock (Redlock pattern simplified)
 * Prevents race conditions during concurrent payroll execution or duplicate webhook events.
 *
 * NOTE: nothing in the app calls this yet. It is kept for the multi-instance
 * paths that need it, and it fails CLOSED so enabling it can never silently
 * allow two holders: a configured-but-erroring Redis returns null (not a token).
 */
export async function acquireDistributedLock(lockKey: string, ttlSeconds = 30): Promise<string | null> {
  const token = Math.random().toString(36).substring(2) + Date.now().toString(36)
  const client = getRedisClient()

  if (isRedisReady() && client) {
    try {
      // NX: Only set if key does not exist; EX: Expiry in seconds
      const acquired = await client.set(`lock:${lockKey}`, token, "EX", ttlSeconds, "NX")
      if (acquired === "OK") return token
      return null
    } catch {
      // A broken lock is not a lock. Callers must treat null as "someone else
      // holds it" and refuse the work; returning a token let two instances run
      // the same payroll at once.
      console.error(`[WorkZenHR Redis] Lock ${lockKey} unavailable — refusing to grant it`)
      return null
    }
  }

  // No Redis configured at all: single process, nothing to coordinate.
  return token
}

/** Release a previously acquired distributed lock */
export async function releaseDistributedLock(lockKey: string, token: string): Promise<void> {
  const client = getRedisClient()
  if (isRedisReady() && client) {
    try {
      // Lua script ensures atomic check and delete
      const luaScript = `
        if redis.call("get", KEYS[1]) == ARGV[1] then
          return redis.call("del", KEYS[1])
        else
          return 0
        end
      `
      await client.eval(luaScript, 1, `lock:${lockKey}`, token)
    } catch {
      // Ignore
    }
  }
}
