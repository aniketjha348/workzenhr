"use client"
// API client + data-fetching hooks (fetch wrapper with typed errors)
import { useCallback, useEffect, useRef, useState } from "react"

export class ApiClientError extends Error {
  constructor(public status: number, message: string, public code?: string, public data?: unknown) {
    super(message)
  }
}

export async function api<T = unknown>(path: string, options: RequestInit & { json?: unknown } = {}): Promise<T> {
  const { json, ...rest } = options
  const res = await fetch(path, {
    ...rest,
    headers: {
      ...(json !== undefined ? { "Content-Type": "application/json" } : {}),
      ...(rest.headers || {}),
    },
    body: json !== undefined ? JSON.stringify(json) : rest.body,
  })
  const contentType = res.headers.get("content-type") || ""
  if (!contentType.includes("application/json")) {
    if (!res.ok) throw new ApiClientError(res.status, `Request failed (${res.status})`)
    return (await res.text()) as unknown as T
  }
  const data = await res.json()
  if (!res.ok) throw new ApiClientError(res.status, data.error || `Request failed (${res.status})`, data.code, data)
  return data as T
}

export interface UseApiState<T> {
  data: T | null
  loading: boolean
  error: string | null
  errorCode?: string
  refresh: () => void
}

export function useApi<T = unknown>(path: string | null, deps: unknown[] = []): UseApiState<T> {
  const [data, setData] = useState<T | null>(null)
  const [loading, setLoading] = useState(!!path)
  const [error, setError] = useState<string | null>(null)
  const [errorCode, setErrorCode] = useState<string | undefined>()
  const [tick, setTick] = useState(0)
  const mounted = useRef(true)

  useEffect(() => {
    mounted.current = true
    return () => { mounted.current = false }
  }, [])

  const refresh = useCallback(() => setTick((t) => t + 1), [])

  useEffect(() => {
    let active = true
    const apply = (fn: () => void) => { if (active) fn() }

    if (!path) {
      // defer state updates out of the effect body (async boundary)
      void Promise.resolve().then(() => apply(() => { setData(null); setLoading(false); setError(null); setErrorCode(undefined) }))
      return () => { active = false }
    }

    void Promise.resolve().then(() => apply(() => { setLoading(true); setError(null); setErrorCode(undefined) }))
    api<T>(path)
      .then((d) => apply(() => { setData(d); setLoading(false) }))
      .catch((e) => apply(() => { setError(e.message || "Request failed"); setErrorCode(e.code); setLoading(false) }))
    return () => { active = false }
  }, [path, tick, ...deps])

  return { data, loading, error, errorCode, refresh }
}

// small helper for POST/PATCH/DELETE with toast-on-error pattern
export async function mutate<T = { ok: boolean; message?: string }>(
  path: string, method: "POST" | "PATCH" | "DELETE" | "PUT", json?: unknown,
): Promise<T> {
  return api<T>(path, { method, json })
}

export async function upload<T = { ok: boolean; message?: string }>(path: string, formData: FormData): Promise<T> {
  return api<T>(path, { method: "POST", body: formData })
}
