"use client"
// Auth surfaces: login (platform admin / tenant workspace) + signup (provisioning flow)
import { useEffect, useMemo, useState } from "react"
import { useRouter } from "next/navigation"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Building2, Check, Loader2, LockKeyhole, Mail, User, Globe, ShieldCheck } from "lucide-react"
import { api, ApiClientError, mutate } from "@/lib/client/api"
import { useSessionStore, type Session } from "@/components/hrms/app-root"
import { Logo } from "@/components/hrms/landing"
import { cn } from "@/lib/utils"

function AuthShell({ children, footer }: { children: React.ReactNode; footer?: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col bg-stone-50">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-16 max-w-6xl items-center px-4 sm:px-6">
          <a href="#/" className="flex items-center gap-2.5">
            <span className="flex h-7 w-7 items-center justify-center rounded-[7px] bg-emerald-700 text-white">
              <Globe className="h-4 w-4" />
            </span>
            <span className="text-[15px] font-semibold tracking-tight text-stone-900">Meridian HR</span>
          </a>
        </div>
      </header>
      <main className="flex flex-1 items-center justify-center px-4 py-10">
        <div className="w-full max-w-md">
          {children}
        </div>
      </main>
      <footer className="py-6 text-center text-xs text-stone-400">{footer || "© Meridian HR — multi-tenant HRMS"}</footer>
    </div>
  )
}

const DEMO_ACCOUNTS = {
  platform: [
    { email: "admin@meridianhr.io", label: "Super Admin", password: "SuperAdmin@123" },
    { email: "support@meridianhr.io", label: "Support Agent", password: "Support@123" },
    { email: "finance@meridianhr.io", label: "Finance", password: "Finance@123" },
  ],
  tenant: [
    { email: "owner@acme.com", label: "Acme · Owner", password: "Acme@123", workspace: "acme" },
    { email: "hr@acme.com", label: "Acme · HR Admin", password: "Acme@123", workspace: "acme" },
    { email: "payroll@acme.com", label: "Acme · Payroll Admin", password: "Acme@123", workspace: "acme" },
    { email: "manager@acme.com", label: "Acme · Dept Manager", password: "Acme@123", workspace: "acme" },
    { email: "recruiter@acme.com", label: "Acme · Recruiter", password: "Acme@123", workspace: "acme" },
    { email: "employee@acme.com", label: "Acme · Employee (ESS)", password: "Acme@123", workspace: "acme" },
    { email: "owner@technova.com", label: "Technova · Owner", password: "Technova@123", workspace: "technova" },
  ],
}

export function LoginView({ navigate, mode }: { navigate: (to: string) => void; mode: "platform" | "tenant" }) {
  const [tab, setTab] = useState<"tenant" | "platform">(mode === "platform" ? "platform" : "tenant")
  const [email, setEmail] = useState("")
  const [password, setPassword] = useState("")
  const [workspace, setWorkspace] = useState("")
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const submit = async (e?: React.FormEvent) => {
    e?.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const res = await api<{ redirect: string }>("/api/v1/auth/login", {
        method: "POST",
        json: { mode: tab, email, password, workspace: tab === "tenant" ? workspace || undefined : undefined },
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

  const fillDemo = (acc: { email: string; password: string; workspace?: string }) => {
    setEmail(acc.email); setPassword(acc.password); if (acc.workspace) setWorkspace(acc.workspace)
    setError(null)
  }

  return (
    <AuthShell>
      <Card className="border-stone-200 shadow-sm">
        <CardHeader className="pb-2">
          <CardTitle className="text-lg">Log in</CardTitle>
          <CardDescription>Platform administration and tenant workspaces use separate accounts.</CardDescription>
        </CardHeader>
        <CardContent>
          <Tabs value={tab} onValueChange={(v) => { setTab(v as "tenant" | "platform"); setError(null) }}>
            <TabsList className="grid w-full grid-cols-2">
              <TabsTrigger value="tenant" className="text-sm"><Building2 className="mr-1.5 h-4 w-4" />Workspace</TabsTrigger>
              <TabsTrigger value="platform" className="text-sm"><ShieldCheck className="mr-1.5 h-4 w-4" />Platform</TabsTrigger>
            </TabsList>

            <form onSubmit={submit} className="mt-5 space-y-4">
              <TabsContent value="tenant" className="mt-0 space-y-4">
                <div className="space-y-1.5">
                  <Label htmlFor="workspace">Workspace subdomain <span className="text-stone-400">(optional)</span></Label>
                  <div className="flex items-center">
                    <Input id="workspace" value={workspace} onChange={(e) => setWorkspace(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, ""))} placeholder="acme" className="h-10 rounded-r-none border-stone-200" />
                    <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 text-sm text-stone-500">.meridianhr.io</span>
                  </div>
                </div>
              </TabsContent>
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
                  <Input id="password" type="password" required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="••••••••" className="h-10 border-stone-200 pl-8" autoComplete="current-password" />
                </div>
              </div>
              {error && <p role="alert" className="rounded-md bg-rose-50 px-3 py-2 text-sm text-rose-700 ring-1 ring-inset ring-rose-600/20">{error}</p>}
              <Button type="submit" disabled={submitting} className="h-10 w-full bg-emerald-700 hover:bg-emerald-800">
                {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
                {submitting ? "Signing in…" : "Log in"}
              </Button>
            </form>
          </Tabs>

          <div className="mt-6 rounded-lg border border-stone-200 bg-stone-50 p-3">
            <p className="text-xs font-medium text-stone-500">Demo accounts (click to fill):</p>
            <div className="mt-2 grid max-h-40 grid-cols-1 gap-1.5 overflow-y-auto pr-1">
              {DEMO_ACCOUNTS[tab].map((acc) => (
                <button key={acc.email} onClick={() => fillDemo(acc)} className="flex items-center justify-between rounded-md border border-stone-200 bg-white px-2.5 py-1.5 text-left text-xs text-stone-600 transition-colors hover:border-emerald-300 hover:bg-emerald-50">
                  <span><span className="font-medium text-stone-800">{acc.label}</span><span className="ml-2 text-stone-400">{acc.email}</span></span>
                </button>
              ))}
            </div>
            <p className="mt-2 text-[11px] text-stone-400">Passwords: SuperAdmin@123 / Acme@123 / Technova@123</p>
          </div>

          <p className="mt-4 text-center text-sm text-stone-500">
            New organization? <button onClick={() => navigate("/signup")} className="font-medium text-emerald-700 hover:underline">Start your free trial</button>
          </p>
        </CardContent>
      </Card>
    </AuthShell>
  )
}

export function SignupView({ navigate }: { navigate: (to: string) => void }) {
  const router = useRouter()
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
      const res = await mutate<{ ok: boolean; slug: string; workspaceUrl: string }>("/api/v1/auth/signup", "POST", {
        orgName, slug, ownerName, email, password, planCode,
      })
      toast.success(`Workspace ${res.workspaceUrl} provisioned`, { description: "Verification email simulated. You are now signed in as the organization owner." })
      await useSessionStore.getState().load()
      navigate("/app")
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
                <span className="flex h-10 items-center rounded-r-md border border-l-0 border-stone-200 bg-stone-50 px-3 text-sm text-stone-500">.meridianhr.io</span>
              </div>
              <div className="min-h-[20px] text-xs" aria-live="polite">
                {slugState.checking && <span className="text-stone-400">Checking availability…</span>}
                {!slugState.checking && slugOk && <span className="inline-flex items-center gap-1 text-emerald-700"><Check className="h-3.5 w-3.5" />{slugState.subdomain} is available</span>}
                {!slugState.checking && slugState.available === false && <span className="text-rose-600">{slugState.error}</span>}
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
              Already have an account? <button type="button" onClick={() => navigate("/login")} className="font-medium text-emerald-700 hover:underline">Log in</button>
            </p>
          </form>
        </CardContent>
      </Card>
    </AuthShell>
  )
}
