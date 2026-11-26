"use client"

import { useState, type FormEvent } from "react"
import { ArrowRight, Building2, CheckCircle2, Search } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { WorkZenLogo } from "@/components/hrms/logo"
import { ROOT_DOMAIN, hostUrl, tenantHost } from "@/lib/host"
import { api } from "@/lib/client/api"

type SlugLookupResult = {
  available: boolean
  error?: string | null
  subdomain?: string
  workspaceName?: string | null
  workspaceStatus?: string | null
}

export function WorkspaceFinder({ navigate }: { navigate: (to: string) => void }) {
  const [slug, setSlug] = useState("")
  const [checking, setChecking] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [foundTenant, setFoundTenant] = useState<{ slug: string; name: string } | null>(null)

  const handleLookup = async (e: FormEvent) => {
    e.preventDefault()
    const clean = slug.toLowerCase().trim().replace(/[^a-z0-9-]/g, "")
    if (!clean) {
      setError("Enter your organization's workspace address")
      return
    }
    setChecking(true)
    setError(null)
    setFoundTenant(null)
    try {
      const res = await api<SlugLookupResult>(`/api/v1/auth/slugs/${encodeURIComponent(clean)}`)
      // The lookup endpoint answers HTTP 200 with `available`, `workspaceName`
      // and `workspaceStatus`; `error` is informational ("already taken") and
      // must not be treated as a failed lookup for a real workspace.
      if (res.available) {
        setError(`No active workspace found at ${clean}.${ROOT_DOMAIN.split(":")[0]}.`)
      } else if (res.workspaceStatus === "SUSPENDED") {
        setError(`The ${clean} workspace is suspended. Contact your workspace administrator.`)
      } else if (res.workspaceName) {
        setFoundTenant({ slug: clean, name: res.workspaceName })
      } else {
        setError(res.error || "Could not verify workspace")
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not verify workspace")
    } finally {
      setChecking(false)
    }
  }

  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-stone-50 px-4 py-12 text-stone-900">
      <div className="w-full max-w-md rounded-2xl border border-stone-200 bg-white p-7 shadow-sm sm:p-8">
        <div className="flex items-center justify-between">
          <WorkZenLogo onClick={() => navigate("/")} size="sm" />
          <button
            type="button"
            onClick={() => navigate("/")}
            className="text-xs font-medium text-stone-500 hover:text-stone-900"
          >
            Back to home
          </button>
        </div>

        <div className="mt-6">
          <h1 className="text-xl font-semibold tracking-tight text-stone-900">
            Find your workspace
          </h1>
          <p className="mt-1.5 text-sm text-stone-600">
            Enter your company&apos;s WorkZenHR address to sign in to your organization.
          </p>
        </div>

        <form onSubmit={handleLookup} className="mt-6 space-y-4">
          <div>
            <label htmlFor="workspace-slug" className="block text-xs font-medium text-stone-700">
              Workspace URL
            </label>
            <div className="mt-1.5 flex items-center rounded-lg border border-stone-300 bg-white focus-within:border-emerald-600 focus-within:ring-2 focus-within:ring-emerald-600/20">
              <Input
                id="workspace-slug"
                value={slug}
                onChange={(e) => {
                  setSlug(e.target.value.toLowerCase())
                  setError(null)
                  setFoundTenant(null)
                }}
                placeholder="your-company"
                autoComplete="off"
                className="border-0 bg-transparent shadow-none focus-visible:ring-0"
              />
              <span className="shrink-0 pr-3 text-xs font-medium text-stone-400">
                .{ROOT_DOMAIN.split(":")[0]}
              </span>
            </div>
          </div>

          {error && (
            <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
              {error}
            </p>
          )}

          {foundTenant && (
            <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-4">
              <div className="flex items-center gap-2 text-xs font-medium text-emerald-800">
                <CheckCircle2 className="h-4 w-4 text-emerald-700" />
                Workspace verified
              </div>
              <div className="mt-2 flex items-center justify-between gap-3">
                <div className="flex items-center gap-2 min-w-0">
                  <Building2 className="h-4 w-4 shrink-0 text-emerald-700" />
                  <span className="truncate text-sm font-semibold text-stone-900">{foundTenant.name}</span>
                </div>
                <Button
                  type="button"
                  size="sm"
                  className="shrink-0 bg-emerald-700 hover:bg-emerald-800"
                  onClick={() => navigate(hostUrl(tenantHost(foundTenant.slug), "/login"))}
                >
                  Continue <ArrowRight className="ml-1.5 h-3.5 w-3.5" />
                </Button>
              </div>
            </div>
          )}

          <Button
            type="submit"
            disabled={checking}
            className="w-full bg-emerald-700 hover:bg-emerald-800"
          >
            <Search className="mr-2 h-4 w-4" />
            {checking ? "Checking workspace…" : "Find workspace"}
          </Button>
        </form>

        <div className="mt-6 border-t border-stone-100 pt-4 text-center text-xs text-stone-500">
          Setting up a new organization?{" "}
          <button
            type="button"
            onClick={() => navigate("/signup?plan=STARTER")}
            className="font-semibold text-emerald-700 hover:underline"
          >
            Create a free workspace
          </button>
        </div>
      </div>
    </div>
  )
}
