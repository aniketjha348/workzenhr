"use client"
// API client + data-fetching hooks (fetch wrapper with typed errors)
import { useCallback, useEffect, useRef, useState } from "react"
import { HOST_HEADER, parseHash, classifyHost, tenantHost, ADMIN_HOST, WWW_HOST } from "@/lib/host"

export class ApiClientError extends Error {
  constructor(public status: number, message: string, public code?: string, public data?: unknown) {
    super(message)
  }
}

/**
 * Sandbox transport for the virtual host: when the hash encodes a subdomain
 * (e.g. #/acme.workzenhr.in) or when the browser visits a real subdomain
 * (e.g. acme.localhost:3000), every API call carries it in `X-WorkZenHR-Host`
 * — the stand-in for the browser's Host header in production subdomain mode.
 */
function currentVirtualHost(): string | null {
  if (typeof window === "undefined") return null

  // 1. Real subdomain resolution (e.g. acme.localhost:3000 or acme.workzenhr.in)
  const browserHk = classifyHost(window.location.hostname)
  if (browserHk.kind === "tenant") return tenantHost(browserHk.slug)
  if (browserHk.kind === "admin") return ADMIN_HOST

  // 2. Hash-encoded virtual host (sandbox mode)
  const { host, hostExplicit } = parseHash(window.location.hash)
  return hostExplicit ? host : null
}

export async function api<T = unknown>(path: string, options: RequestInit & { json?: unknown } = {}): Promise<T> {
  const { json, ...rest } = options
  const vHost = currentVirtualHost()
  const res = await fetch(path, {
    ...rest,
    headers: {
      ...(json !== undefined ? { "Content-Type": "application/json" } : {}),
      ...(vHost ? { [HOST_HEADER]: vHost } : {}),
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

    const controller = new AbortController()
    void Promise.resolve().then(() => apply(() => { setLoading(true); setError(null); setErrorCode(undefined) }))
    api<T>(path, { signal: controller.signal })
      .then((d) => apply(() => { setData(d); setLoading(false) }))
      .catch((e) => {
        if (controller.signal.aborted) return
        apply(() => { setError(e.message || "Request failed"); setErrorCode(e.code); setLoading(false) })
      })
    return () => { active = false; controller.abort() }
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

/**
 * Download a file through `api()` so sandbox requests carry the virtual-host
 * header (a plain <a href>/window.open URL cannot set it and resolves against
 * the www host). The blob URL is revoked once the browser has started the
 * download. Pass `openInNewTab` for documents meant to be viewed inline.
 */
export async function downloadViaApi(path: string, filename: string, openInNewTab = false): Promise<void> {
  const vHost = currentVirtualHost()
  const res = await fetch(path, {
    headers: vHost ? { [HOST_HEADER]: vHost } : {},
  })
  if (!res.ok) throw new ApiClientError(res.status, `Download failed (${res.status})`)
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement("a")
  anchor.href = url
  if (!openInNewTab) anchor.download = filename
  if (openInNewTab) {
    anchor.target = "_blank"
    anchor.rel = "noopener noreferrer"
  }
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000)
}
