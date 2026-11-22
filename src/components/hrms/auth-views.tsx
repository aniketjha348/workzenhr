"use client"
// Auth surfaces, organized by virtual host (production subdomain model):
//   {slug}.workzenhr.in/login → tenant sign-in (email + password ONLY — the
//                               workspace identity comes from the host itself)
//   admin.workzenhr.in/login  → platform administration sign-in
//   www.workzenhr.in/login    → workspace FINDER (locates your sign-in page;
//                               not a login form — no credentials here)
//   www.workzenhr.in/signup   → workspace provisioning flow
import { useEffect, useMemo, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Building2, Check, Loader2, LockKeyhole, Mail, User, ShieldCheck, ArrowRight, Globe, AlertTriangle, Eye, EyeOff } from "lucide-react"
import { api, ApiClientError, mutate } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { WorkZenLogo } from "@/components/hrms/logo"
import { ADMIN_HOST, ROOT_DOMAIN, WWW_HOST, tenantHost, hostUrl } from "@/lib/host"
import { cn } from "@/lib/utils"

function AuthShell({ children, footer }: { children: React.ReactNode; footer?: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col bg-stone-50">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <WorkZenLogo onClick={() => { window.location.hash = "/" }} />
          <p className="hidden text-xs text-stone-400 sm:block">{ROOT_DOMAIN} — multi-tenant HRMS</p>
        </div>
      </header>
      <main className="flex flex-1 items-center justify-center px-4 py-10">
        <div className="w-full max-w-md">
          {children}
        </div>
      </main>
      <footer className="pb-[env(safe-area-inset-bottom)] py-6 text-center text-xs text-stone-400">{footer || `© ${new Date().getFullYear()} WorkZenHR`}</footer>
    </div>
  )
}

const PLATFORM_ACCOUNTS = [
  { email: "admin@workzenhr.in", label: "Super Admin", password: "SuperAdmin@123" },
  { email: "support@workzenhr.in", label: "Support Agent", password: "Support@123" },
  { email: "finance@workzenhr.in", label: "Finance", password: "Finance@123" },
]

const TENANT_ACCOUNTS = [
  { email: "owner@acme.com", label: "Owner", password: "Acme@123", workspace: "acme" },
  { email: "hr@acme.com", label: "HR Admin", password: "Acme@123", workspace: "acme" },
  { email: "payroll@acme.com", label: "Payroll Admin", password: "Acme@123", workspace: "acme" },
  { email: "manager@acme.com", label: "Dept Manager", password: "Acme@123", workspace: "acme" },
  { email: "recruiter@acme.com", label: "Recruiter", password: "Acme@123", workspace: "acme" },
  { email: "employee@acme.com", label: "Employee (ESS)", password: "Acme@123", workspace: "acme" },
  { email: "owner@technova.com", label: "Owner", password: "Technova@123", workspace: "technova" },
]

// ---------------------------------------------------------------------------
// Workspace finder — www.workzenhr.in/login
// Locates an organization's sign-in page. No credentials are collected here.
// ---------------------------------------------------------------------------
export function WorkspaceFinderView({ navigate }: { navigate: (to: string) => void }) {
  const [name, setName] = useState("")
  const [state, setState] = useState<{ checking: boolean; exists: boolean | null; workspaceName: string | null; error: string | null }>({ checking: false, exists: null, workspaceName: null, error: null })

  const slug = name.toLowerCase().trim().replace(/[^a-z0-9-]/g, "").slice(0, 30)

  useEffect(() => {
    if (!slug) {
      void Promise.resolve().then(() => setState({ checking: false, exists: null, workspaceName: null, error: null }))
      return
    }
    void Promise.resolve().then(() => setState((s) => ({ ...s, checking: true })))
    const t = setTimeout(async () => {
      try {
        const res = await api<{ available: boolean; error: string | null; workspaceName: string | null; workspaceStatus: string | null }>(`/api/v1/auth/slugs/${encodeURIComponent(slug)}`)
        setState({ checking: false, exists: !res.available && !!res.workspaceName, workspaceName: res.workspaceName, error: res.error })
      } catch {
        setState({ checking: false, exists: null, workspaceName: null, error: "Could not look up that workspace" })
      }
    }, 350)
    return () => clearTimeout(t)
  }, [slug])

  const DEMO_HOSTS = [
    { slug: "acme", name: "Acme Industries Pvt. Ltd." },
    { slug: "technova", name: "Technova Labs" },
  ]

  return (
    <AuthShell>
      <Card className="border-stone-200 shadow-sm">
        <CardHeader className="pb-2">
          <CardTitle className="text-lg">Find your workspace</CardTitle>
          <CardDescription>
            Each organization signs in on its own address. Enter your workspace name to continue to its sign-in page.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <form
            onSubmit={(e) => { e.preventDefault(); if (state.exists) navigate(hostUrl(tenantHost(slug), "/login")) }}
            className="space-y-4"
          >
            <div className="space-y-1.5">
              <Label htmlFor="ws">Workspace name</Label>
              <div className="flex items-center">
                <span className="flex h-10 items-center rounded-l-md border border-r-0 border-stone-200 bg-stone-50 pl-3 pr-2 text-sm text-stone-500"><Building2 className="h-4 w-4" /></span>
                <Input
                  id="ws" value={name}
                  onChange={(e) => setName(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, ""))}
                  placeholder="your-company"
                  className="h-10 rounded-none border-stone-200"
                  autoComplete="off"
                />
                <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 text-sm text-stone-500">.{ROOT_DOMAIN}</span>
              </div>
              <div className="min-h-[20px] text-xs" aria-live="polite">
                {state.checking && slug && <span className="text-stone-400">Looking up {slug}.{ROOT_DOMAIN}…</span>}
                {!state.checking && state.exists && (
                  <span className="inline-flex items-center gap-1 text-emerald-700"><Check className="h-3.5 w-3.5" />{state.workspaceName} · {slug}.{ROOT_DOMAIN}</span>
                )}
                {!state.checking && slug && state.exists === false && (
                  <span className="text-stone-500">No workspace named “{slug}” yet. <button type="button" onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="font-medium text-emerald-700 hover:underline">Start your free trial</button></span>
                )}
              </div>
            </div>
            <Button type="submit" disabled={!state.exists} className="h-10 w-full bg-emerald-700 hover:bg-emerald-800">
              Continue to sign in <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
          </form>

          <div className="mt-6 rounded-lg border border-stone-200 bg-stone-50 p-3">
            <p className="text-xs font-medium text-stone-500">Demo workspaces in this deployment:</p>
            <div className="mt-2 space-y-1.5">
              {DEMO_HOSTS.map((d) => (
                <button key={d.slug} onClick={() => navigate(hostUrl(tenantHost(d.slug), "/login"))} className="flex w-full items-center justify-between rounded-md border border-stone-200 bg-white px-2.5 py-1.5 text-left text-xs text-stone-600 transition-colors hover:border-emerald-300 hover:bg-emerald-50">
                  <span><span className="font-medium text-stone-800">{d.name}</span><span className="ml-2 text-stone-400">{tenantHost(d.slug)}</span></span>
                  <ArrowRight className="h-3.5 w-3.5 text-stone-400" />
                </button>
              ))}
            </div>
          </div>

          <p className="mt-4 text-center text-sm text-stone-500">
            Platform administrator?{" "}
            <button onClick={() => navigate(hostUrl(ADMIN_HOST, "/login"))} className="inline-flex items-center gap-1 font-medium text-emerald-700 hover:underline">
              Sign in at {ADMIN_HOST} <ShieldCheck className="h-3.5 w-3.5" />
            </button>
          </p>
        </CardContent>
      </Card>
    </AuthShell>
  )
}

// ---------------------------------------------------------------------------
// Tenant sign-in — {slug}.workzenhr.in/login
// The workspace identity comes from the host; the form asks for credentials only.
// ---------------------------------------------------------------------------
export function LoginView({ navigate, mode, workspaceSlug }: { navigate: (to: string) => void; mode: "platform" | "tenant"; workspaceSlug?: string }) {
  const [email, setEmail] = useState("")
  const [password, setPassword] = useState("")
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [workspaceName, setWorkspaceName] = useState<string | null>(null)

  const demoAccounts = useMemo(() => {
    if (mode === "platform") return PLATFORM_ACCOUNTS
    return workspaceSlug ? TENANT_ACCOUNTS.filter((a) => a.workspace === workspaceSlug) : []
  }, [mode, workspaceSlug])

  // Resolve the workspace display name for the sign-in header
  useEffect(() => {
    if (mode !== "tenant" || !workspaceSlug) return
    let active = true
    api<{ workspaceName: string | null }>(`/api/v1/auth/slugs/${encodeURIComponent(workspaceSlug)}`)
      .then((r) => { if (active) setWorkspaceName(r.workspaceName) })
      .catch(() => {})
    return () => { active = false }
  }, [mode, workspaceSlug])

  const submit = async (e?: React.FormEvent) => {
    e?.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const res = await api<{ redirect: string }>("/api/v1/auth/login", {
        method: "POST",
        json: { mode, email, password },
      })
      toast.success("Welcome back")
      await useSessionStore.getState().load() // refresh session before surfacing guard re-evaluates
      navigate(res.redirect)
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Login failed"
      setError(msg)
    } finally {
      setSubmitting(false)
    }
  }

  const fillDemo = (acc: { email: string; password: string }) => {
    setEmail(acc.email); setPassword(acc.password)
    setError(null)
  }

  const isTenant = mode === "tenant" && !!workspaceSlug

  return (
    <AuthShell>
      <Card className="border-stone-200 shadow-sm">
        <CardHeader className="pb-2">
          {isTenant ? (
            <>
              <CardTitle className="text-lg">Sign in to {workspaceName || `${workspaceSlug}.${ROOT_DOMAIN}`}</CardTitle>
              <CardDescription className="flex items-center gap-1.5">
                <Globe className="h-3.5 w-3.5 text-stone-400" />
                {workspaceSlug}.{ROOT_DOMAIN} · a WorkZenHR workspace
              </CardDescription>
            </>
          ) : (
            <>
              <CardTitle className="text-lg">Platform administration</CardTitle>
              <CardDescription className="flex items-center gap-1.5">
                <ShieldCheck className="h-3.5 w-3.5 text-stone-400" />
                {ADMIN_HOST} · authorized personnel only — all access is audit-logged
              </CardDescription>
            </>
          )}
        </CardHeader>
        <CardContent>
          <form onSubmit={submit} className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="email">Email</Label>
              <div className="relative">
                <Mail className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input id="email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@company.com" className="h-10 border-stone-200 pl-8" autoComplete="email" />
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="password">Password</Label>
              <div className="relative">
                <LockKeyhole className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input
                  id="password" type={showPassword ? "text" : "password"} required value={password}
                  onChange={(e) => setPassword(e.target.value)} placeholder="Enter your password"
                  className="h-10 border-stone-200 pl-8 pr-9" autoComplete="current-password"
                />
                <button
                  type="button" onClick={() => setShowPassword((v) => !v)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  aria-pressed={showPassword}
                  className="absolute right-2 top-1/2 -translate-y-1/2 rounded-sm p-1 text-stone-400 transition-colors hover:text-stone-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>
            {error && <p role="alert" className="rounded-md bg-rose-50 px-3 py-2 text-sm text-rose-700 ring-1 ring-inset ring-rose-600/20">{error}</p>}
            <Button type="submit" disabled={submitting} className="h-10 w-full bg-emerald-700 hover:bg-emerald-800">
              {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
              {submitting ? "Signing in…" : "Log in"}
            </Button>
          </form>

          {demoAccounts.length > 0 && (
            <div className="mt-6 rounded-lg border border-stone-200 bg-stone-50 p-3">
              <p className="text-xs font-medium text-stone-500">Demo accounts on this host (click to fill):</p>
              <div className="mt-2 grid max-h-40 grid-cols-1 gap-1.5 overflow-y-auto pr-1">
                {demoAccounts.map((acc) => (
                  <button key={acc.email} onClick={() => fillDemo(acc)} className="flex items-center justify-between rounded-md border border-stone-200 bg-white px-2.5 py-1.5 text-left text-xs text-stone-600 transition-colors hover:border-emerald-300 hover:bg-emerald-50">
                    <span><span className="font-medium text-stone-800">{acc.label}</span><span className="ml-2 text-stone-400">{acc.email}</span></span>
                  </button>
                ))}
              </div>
              <p className="mt-2 text-[11px] text-stone-400">Passwords: {mode === "platform" ? "SuperAdmin@123 / Support@123 / Finance@123" : "Acme@123 / Technova@123"}</p>
            </div>
          )}

          {isTenant ? (
            <div className="mt-4 space-y-2 text-center text-sm text-stone-500">
              <p>
                Not your workspace?{" "}
                <button onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="font-medium text-emerald-700 hover:underline">Find your workspace</button>
              </p>
              <p className="text-xs text-stone-400">
                New organization? <button onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))} className="font-medium text-emerald-700 hover:underline">Start your free trial</button>
              </p>
            </div>
          ) : (
            <p className="mt-4 text-center text-sm text-stone-500">
              Looking for your organization&apos;s workspace?{" "}
              <button onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="font-medium text-emerald-700 hover:underline">Find your workspace</button>
            </p>
          )}
        </CardContent>
      </Card>
    </AuthShell>
  )
}

// ---------------------------------------------------------------------------
// Signup — www.workzenhr.in/signup (provisioning happens on the www host;
// on success you land on your new workspace host, already signed in).
// ---------------------------------------------------------------------------
export function SignupView({ navigate }: { navigate: (to: string) => void }) {
  const [orgName, setOrgName] = useState("")
  const [slug, setSlug] = useState("")
  const [slugTouched, setSlugTouched] = useState(false)
  const [ownerName, setOwnerName] = useState("")
  const [email, setEmail] = useState("")
  const [password, setPassword] = useState("")
  const [planCode, setPlanCode] = useState("PROFESSIONAL")
  const [slugState, setSlugState] = useState<{ checking: boolean; available: boolean | null; error: string | null; subdomain?: string }>({ checking: false, available: null, error: null })
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // auto-suggest slug from org name
  useEffect(() => {
    if (!slugTouched) {
      const s = orgName.toLowerCase().trim().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 30)
      setSlug(s)
    }
  }, [orgName, slugTouched])

  // live availability check (debounced)
  useEffect(() => {
    if (!slug || !slugTouched) return
    setSlugState({ checking: true, available: null, error: null })
    const t = setTimeout(async () => {
      try {
        const res = await api<{ available: boolean; error: string | null; subdomain?: string }>(`/api/v1/auth/slugs/${encodeURIComponent(slug)}`)
        setSlugState({ checking: false, available: res.available, error: res.error, subdomain: res.subdomain })
      } catch {
        setSlugState({ checking: false, available: null, error: "Could not verify availability" })
      }
    }, 350)
    return () => clearTimeout(t)
  }, [slug, slugTouched])

  const planOptions = useMemo(() => ([
    { code: "STARTER", label: "Starter — Free, up to 10 employees" },
    { code: "PROFESSIONAL", label: "Professional — ₹249/employee/mo (14-day trial)" },
    { code: "BUSINESS", label: "Business — ₹449/employee/mo (14-day trial)" },
    { code: "ENTERPRISE", label: "Enterprise — ₹699/employee/mo" },
  ]), [])

  useEffect(() => {
    const plan = new URLSearchParams(window.location.hash.split("?")[1] || "").get("plan")
    if (plan && ["STARTER", "PROFESSIONAL", "BUSINESS", "ENTERPRISE"].includes(plan)) setPlanCode(plan)
  }, [])

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    if (slugState.available === false) {
      setError(slugState.error || "Choose a different subdomain")
      return
    }
    setSubmitting(true)
    try {
      const res = await mutate<{ ok: boolean; slug: string; workspaceUrl: string; redirect: string }>("/api/v1/auth/signup", "POST", {
        orgName, slug, ownerName, email, password, planCode,
      })
      toast.success(`Workspace ${res.workspaceUrl} provisioned`, { description: "Verification email simulated. You are now signed in as the organization owner." })
      await useSessionStore.getState().load()
      navigate(res.redirect || tenantHost(res.slug))
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Provisioning failed")
    } finally {
      setSubmitting(false)
    }
  }

  const slugOk = slugState.available === true && /^[a-z0-9][a-z0-9-]{1,29}$/.test(slug)

  return (
    <AuthShell footer="Provisioning is transactional — your workspace is created atomically or not at all.">
      <Card className="border-stone-200 shadow-sm">
        <CardHeader className="pb-2">
          <CardTitle className="text-lg">Create your organization</CardTitle>
          <CardDescription>Pick a workspace address — it becomes your dedicated subdomain.</CardDescription>
        </CardHeader>
        <CardContent>
          <form onSubmit={submit} className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="orgName">Organization name</Label>
              <div className="relative">
                <Building2 className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input id="orgName" required value={orgName} onChange={(e) => setOrgName(e.target.value)} placeholder="Acme Industries Pvt. Ltd." className="h-10 border-stone-200 pl-8" />
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="slug">Workspace subdomain</Label>
              <div className="flex items-center">
                <Input
                  id="slug" required value={slug}
                  onChange={(e) => { setSlugTouched(true); setSlug(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, "").slice(0, 30)) }}
                  placeholder="acme"
                  className={cn("h-10 rounded-r-none border-stone-200", slugState.available === false && "border-rose-300 focus-visible:ring-rose-400")}
                />
                <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 text-sm text-stone-500">.{ROOT_DOMAIN}</span>
              </div>
              <div className="min-h-[20px] text-xs" aria-live="polite">
                {slugState.checking && <span className="text-stone-400">Checking availability…</span>}
                {!slugState.checking && slugOk && <span className="inline-flex items-center gap-1 text-emerald-700"><Check className="h-3.5 w-3.5" />{slugState.subdomain} is available</span>}
                {!slugState.checking && slugState.available === false && <span className="inline-flex items-center gap-1 text-rose-600"><AlertTriangle className="h-3.5 w-3.5" />{slugState.error}</span>}
              </div>
            </div>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="ownerName">Your name</Label>
                <div className="relative">
                  <User className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                  <Input id="ownerName" required value={ownerName} onChange={(e) => setOwnerName(e.target.value)} placeholder="Aarav Mehta" className="h-10 border-stone-200 pl-8" />
                </div>
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="email">Work email</Label>
                <div className="relative">
                  <Mail className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                  <Input id="email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@acme.com" className="h-10 border-stone-200 pl-8" />
                </div>
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="password">Password <span className="text-stone-400">(min 8 chars)</span></Label>
              <div className="relative">
                <LockKeyhole className="absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-stone-400" />
                <Input id="password" type="password" required minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Create a strong password" className="h-10 border-stone-200 pl-8" autoComplete="new-password" />
              </div>
            </div>
            <div className="space-y-1.5">
              <Label>Plan</Label>
              <Select value={planCode} onValueChange={setPlanCode}>
                <SelectTrigger className="h-10 border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {planOptions.map((p) => <SelectItem key={p.code} value={p.code}>{p.label}</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
            {error && <p role="alert" className="rounded-md bg-rose-50 px-3 py-2 text-sm text-rose-700 ring-1 ring-inset ring-rose-600/20">{error}</p>}
            <Button type="submit" disabled={submitting || (slugTouched && !slugOk)} className="h-10 w-full bg-emerald-700 hover:bg-emerald-800">
              {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
              {submitting ? "Provisioning your workspace…" : "Create workspace"}
            </Button>
            <p className="text-center text-xs text-stone-400">
              Already have an account? <button type="button" onClick={() => navigate(hostUrl(WWW_HOST, "/login"))} className="font-medium text-emerald-700 hover:underline">Find your workspace</button>
            </p>
          </form>
        </CardContent>
      </Card>
    </AuthShell>
  )
}
