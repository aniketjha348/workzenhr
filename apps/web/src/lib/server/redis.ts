// ---------------------------------------------------------------------------
// WorkZenHR Enterprise Redis Manager
// High-throughput caching, session acceleration, and distributed locking.
// Includes circuit-breaker fallback to prevent cascading failures during traffic spikes.
// ---------------------------------------------------------------------------

import Redis from "ioredis"

let redisClient: Redis | null = null
let isConnected = false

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
      // If redis is down, fallback to allowed
      return token
    }
  }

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
