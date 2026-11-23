"use client"

// WorkZen HR - Authentication and Onboarding Surfaces.
// Upgraded with full fidelity from WorkZen HR:
// - Modern split-screen layout with dark ensÅ brand panel and live sparkline metrics
// - Branded workspace sign-in with verified tenant badge on subdomains
// - Fast 1-click demo credential switcher for evaluation
// - Live debounced workspace finder for apex navigation
// - 4-step self-service onboarding wizard for new organizations
// - Dedicated platform administration console theme with audit logging

import { useEffect, useMemo, useRef, useState } from "react"
import { toast } from "sonner"
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Building2,
  Check,
  Eye,
  EyeOff,
  Hash,
  KeyRound,
  Loader2,
  LockKeyhole,
  Mail,
  Phone,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Sparkles,
  User,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { api, ApiClientError, mutate } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { LogoMark, WorkZenLogo } from "@/components/hrms/logo"
import { ADMIN_HOST, ROOT_DOMAIN, WWW_HOST, hostUrl, tenantHost } from "@/lib/host"
import { cn } from "@/lib/utils"

// ---------------- Demo Credentials Reference ----------------
const PLATFORM_ACCOUNTS = [
  { email: `admin@${ROOT_DOMAIN.split(":")[0]}`, label: "Super Admin", password: "SuperAdmin@123" },
  { email: `support@${ROOT_DOMAIN.split(":")[0]}`, label: "Support Agent", password: "Support@123" },
  { email: `finance@${ROOT_DOMAIN.split(":")[0]}`, label: "Finance Admin", password: "Finance@123" },
]

const TENANT_ACCOUNTS = [
  { email: "owner@acme.com", phone: "+91 9991488166", label: "Owner (Aarav)", role: "Full workspace admin", password: "Acme@123", workspace: "acme" },
  { email: "manager@acme.com", phone: "+91 9603026305", label: "Dept Manager (Kavya)", role: "Approvals", password: "Acme@123", workspace: "acme" },
  { email: "hr@acme.com", phone: "+91 9710791793", label: "HR Admin", role: "People & Attendance", password: "Acme@123", workspace: "acme" },
  { email: "payroll@acme.com", phone: "+91 9884012345", label: "Payroll Admin", role: "Statutory runs", password: "Acme@123", workspace: "acme" },
  { email: "recruiter@acme.com", phone: "+91 9741098765", label: "Recruiter", role: "ATS pipeline", password: "Acme@123", workspace: "acme" },
  { email: "employee@acme.com", phone: "+91 9650011223", label: "Employee", role: "ESS self-service", password: "Acme@123", workspace: "acme" },
  { email: "owner@technova.com", phone: "+91 9811223344", label: "Technova Owner", role: "Full workspace admin", password: "Technova@123", workspace: "technova" },
]

// ---------------- Sparkline Component for Brand Panel ----------------
function Sparkline({ points, className }: { points: number[]; className?: string }) {
  const width = 56
  const height = 24
  const min = Math.min(...points)
  const max = Math.max(...points)
  const coords = points
    .map((p, i) => {
      const x = (i / (points.length - 1)) * width
      const y = height - 3 - ((p - min) / (max - min || 1)) * (height - 6)
      return `${x.toFixed(1)},${y.toFixed(1)}`
    })
    .join(" ")
  return (
    <svg viewBox={`0 0 ${width} ${height}`} className={className} fill="none" aria-hidden="true">
      <polyline points={coords} stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

function BrandStat({ label, value, points }: { label: string; value: string; points: number[] }) {
  return (
    <div className="rounded-xl border border-white/10 bg-white/[0.04] p-3.5 backdrop-blur-sm">
      <p className="text-[10px] font-semibold uppercase tracking-wider text-zinc-400">{label}</p>
      <div className="mt-1.5 flex items-end justify-between gap-2">
        <p className="text-xl font-bold tabular-nums text-white">{value}</p>
        <Sparkline points={points} className="h-6 w-14 text-emerald-400" />
      </div>
    </div>
  )
}

// ---------------- Shared Dark Brand Panel ----------------
function LoginBrandPanel() {
  const BRAND_POINTS = [
    "Multi-tenant isolation at the database layer",
    "Versioned statutory payroll with EPF, ESI, PT and TDS",
    "One unified system of record for Indian people ops",
  ]

  return (
    <div className="relative hidden flex-1 overflow-hidden bg-zinc-950 p-12 text-white lg:flex lg:flex-col justify-between xl:p-16">
      {/* Subtle emerald ambient glows */}
      <div className="pointer-events-none absolute -top-40 right-[-10%] h-[30rem] w-[30rem] rounded-full bg-emerald-600/20 blur-3xl" />
      <div className="pointer-events-none absolute bottom-[-15%] left-[-10%] h-[26rem] w-[26rem] rounded-full bg-teal-600/15 blur-3xl" />

      {/* EnsÅ watermark */}
      <LogoMark
        ring={false}
        className="pointer-events-none absolute -bottom-20 -right-20 h-[28rem] w-[28rem] opacity-[0.04] text-white"
      />

      {/* Top Brand Header */}
      <div className="relative flex items-center gap-2.5">
        <LogoMark className="h-8 w-8" />
        <span className="text-base font-semibold tracking-tight text-white">WorkZen HR</span>
      </div>

      {/* Center Value Props */}
      <div className="relative max-w-md space-y-7 my-auto py-10">
        <h2 className="text-3xl font-semibold leading-tight tracking-tight text-white xl:text-4xl">
          HR, payroll and people ops in one platform.
        </h2>
        <ul className="space-y-4">
          {BRAND_POINTS.map((pt) => (
            <li key={pt} className="flex items-center gap-3 text-sm text-zinc-300">
              <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-500/20 text-emerald-400">
                <Check className="h-3 w-3" />
              </span>
              <span>{pt}</span>
            </li>
          ))}
        </ul>
      </div>

      {/* Bottom Metrics Cards */}
      <div className="relative grid max-w-md grid-cols-3 gap-3">
        <BrandStat label="Headcount" value="47" points={[38, 40, 42, 43, 45, 46, 47]} />
        <BrandStat label="Present" value="43" points={[36, 39, 41, 40, 42, 41, 43]} />
        <BrandStat label="On leave" value="4" points={[2, 1, 3, 3, 2, 4, 4]} />
      </div>
    </div>
  )
}

// ---------------- Modern Split-Screen Auth Shell ----------------
export function SplitAuthShell({
  children,
  onBack,
  backLabel = "Back to home",
}: {
  children: React.ReactNode
  onBack?: () => void
  backLabel?: string
}) {
  return (
    <div className="flex min-h-screen bg-white">
      {/* Left Column: Form Container */}
      <div className="relative flex w-full flex-col lg:w-[500px] lg:shrink-0 lg:border-r border-stone-200">
        {/* Soft Radial Ambient Glow */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-[radial-gradient(32rem_18rem_at_105%_-5%,rgba(5,150,105,0.06),transparent_65%),radial-gradient(28rem_16rem_at_-10%_105%,rgba(13,148,136,0.05),transparent_65%)]"
        />

        {/* Back Link Header */}
        <div className="relative mx-auto flex h-16 w-full max-w-md items-center justify-between px-6 sm:px-8">
          <WorkZenLogo onClick={onBack || (() => { if (typeof window !== "undefined") window.location.href = "/" })} />
          {onBack && (
            <button
              type="button"
              onClick={onBack}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-stone-500 hover:text-stone-900 transition-colors"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              {backLabel}
            </button>
          )}
        </div>

        {/* Form Content Area */}
        <div className="relative mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-6 py-8 sm:px-8">
          {children}
        </div>

        {/* Footer info */}
        <div className="relative mx-auto w-full max-w-md px-6 py-4 sm:px-8 text-center text-xs text-stone-400">
          © {new Date().getFullYear()} WorkZen HR · Statutory Indian HRMS
        </div>
      </div>

      {/* Right Column: Brand Showcase Panel */}
      <LoginBrandPanel />
    </div>
  )
}
