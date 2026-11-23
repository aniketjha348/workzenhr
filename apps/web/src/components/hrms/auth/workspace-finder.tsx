"use client"

import { useEffect, useState } from "react"
import { ArrowRight, Check, Loader2 } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { api } from "@/lib/client/api"
import { SplitAuthShell } from "@/components/hrms/auth/shared"
import { ADMIN_HOST, ROOT_DOMAIN, hostUrl, tenantHost } from "@/lib/host"

// 1. WORKSPACE FINDER VIEW (www.workzenhr.in/login)
// ============================================================================
export function WorkspaceFinderView({ navigate }: { navigate: (to: string) => void }) {
  const [name, setName] = useState("")
  const [state, setState] = useState<{
    checking: boolean
    exists: boolean | null
    workspaceName: string | null
    error: string | null
  }>({ checking: false, exists: null, workspaceName: null, error: null })

  const slug = name.toLowerCase().trim().replace(/[^a-z0-9-]/g, "").slice(0, 30)

  useEffect(() => {
    if (!slug) {
      void Promise.resolve().then(() => setState({ checking: false, exists: null, workspaceName: null, error: null }))
      return
    }
    void Promise.resolve().then(() => setState((s) => ({ ...s, checking: true })))
    const t = setTimeout(async () => {
      try {
        const res = await api<{
          available: boolean
          error: string | null
          workspaceName: string | null
          workspaceStatus: string | null
        }>(`/api/v1/auth/slugs/${encodeURIComponent(slug)}`)
        setState({
          checking: false,
          exists: !res.available && !!res.workspaceName,
          workspaceName: res.workspaceName,
          error: res.error,
        })
      } catch {
        setState({ checking: false, exists: null, workspaceName: null, error: "Could not look up that workspace" })
      }
    }, 350)
    return () => clearTimeout(t)
  }, [slug])

  return (
    <SplitAuthShell onBack={() => navigate("/")} backLabel="Back to home">
      <div className="space-y-6">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-stone-900">Find your workspace</h1>
          <p className="mt-1.5 text-sm text-stone-600">
            Each company signs in at its own dedicated address. Enter your workspace name to continue.
          </p>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault()
            if (state.exists) navigate(hostUrl(tenantHost(slug), "/login"))
          }}
          className="space-y-4"
        >
          <div className="space-y-1.5">
            <Label htmlFor="ws-slug" className="text-xs font-semibold text-stone-700">
              Workspace address
            </Label>
            <div className="flex items-center">
              <span className="flex h-10 items-center rounded-l-md border border-r-0 border-stone-200 bg-stone-50 pl-3 pr-2 text-xs font-mono text-stone-400">
                https://
              </span>
              <Input
                id="ws-slug"
                value={name}
                onChange={(e) => setName(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, ""))}
                placeholder="acme"
                className="h-10 rounded-none border-stone-200 font-medium text-stone-900 focus-visible:ring-emerald-600"
                autoComplete="off"
                autoFocus
              />
              <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 text-xs font-mono text-stone-500">
                .{ROOT_DOMAIN}
              </span>
            </div>

            {/* Live Resolver Feedback */}
            <div className="min-h-[22px] text-xs pt-0.5" aria-live="polite">
              {state.checking && slug && (
                <span className="inline-flex items-center gap-1.5 text-stone-500">
                  <Loader2 className="h-3 w-3 animate-spin text-emerald-700" />
                  Resolving {slug}.{ROOT_DOMAIN}...
                </span>
              )}
              {!state.checking && state.exists && (
                <span className="inline-flex items-center gap-1 font-medium text-emerald-700">
                  <Check className="h-3.5 w-3.5" />
                  Found: {state.workspaceName} ({slug}.{ROOT_DOMAIN})
                </span>
              )}
              {!state.checking && slug && state.exists === false && (
                <span className="text-stone-500">
                  No workspace found at "{slug}".{" "}
                  <button
                    type="button"
                    onClick={() => navigate("/signup")}
                    className="font-medium text-emerald-700 hover:underline"
                  >
                    Create it now
                  </button>
                </span>
              )}
              {!state.checking && state.error && (
                <span className="text-rose-600">
                  {state.error}{" "}
                  <button type="button" onClick={() => { const v = name; setName(""); setTimeout(() => setName(v), 0) }} className="font-medium text-emerald-700 hover:underline">Retry</button>
                </span>
              )}
            </div>
          </div>

          <Button
            type="submit"
            disabled={!state.exists}
            className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium"
          >
            Continue to sign-in page <ArrowRight className="ml-2 h-4 w-4" />
          </Button>
        </form>

        {/* Platform Admin Link */}
        <div className="border-t border-stone-100 pt-4 text-center text-xs text-stone-500">
          Platform administrator?{" "}
          <button
            type="button"
            onClick={() => navigate(hostUrl(ADMIN_HOST, "/login"))}
            className="font-semibold text-emerald-700 hover:underline"
          >
            Sign in to Platform Console
          </button>
        </div>
      </div>
    </SplitAuthShell>
  )
}
