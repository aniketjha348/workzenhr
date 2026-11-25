"use client"

// WorkZen HR — authentication surfaces.
// Split-screen sign-in shell with workspace-aware branding.

import { ArrowLeft, Check, Hash, LockKeyhole, ShieldCheck } from "lucide-react"
import { LogoMark, WorkZenLogo } from "@/components/hrms/logo"

const BRAND_POINTS = [
  "Workspace isolation enforced on every request",
  "Versioned statutory payroll with EPF, ESI, PT and TDS",
  "One system of record for people ops in India",
]

function LoginBrandPanel() {
  return (
    <div className="relative hidden flex-1 overflow-hidden border-l border-emerald-900 bg-emerald-950 p-12 text-white lg:flex lg:flex-col justify-between xl:p-16">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 bg-[radial-gradient(40rem_28rem_at_80%_0%,rgba(16,185,129,0.16),transparent_70%)]"
      />
      <LogoMark
        ring={false}
        className="pointer-events-none absolute -bottom-20 -right-20 h-[28rem] w-[28rem] text-white opacity-[0.04]"
      />

      <div className="relative flex items-center gap-2.5">
        <LogoMark className="h-8 w-8" />
        <span className="text-base font-semibold tracking-tight text-white">WorkZen HR</span>
      </div>

      <div className="relative my-auto max-w-md space-y-7 py-10">
        <h2 className="text-3xl font-semibold leading-tight tracking-tight text-white xl:text-4xl">
          HR, payroll and people ops in one platform.
        </h2>
        <ul className="space-y-4">
          {BRAND_POINTS.map((point) => (
            <li key={point} className="flex items-start gap-3 text-sm text-emerald-50/90">
              <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-white/15 text-emerald-200">
                <Check className="h-3 w-3" aria-hidden />
              </span>
              <span>{point}</span>
            </li>
          ))}
        </ul>
      </div>

      <div className="relative flex max-w-md flex-wrap items-center gap-x-5 gap-y-2 border-t border-white/10 pt-5 text-xs text-emerald-100/70">
        <span className="inline-flex items-center gap-1.5"><ShieldCheck className="h-3.5 w-3.5" aria-hidden /> Tenant-isolated data</span>
        <span className="inline-flex items-center gap-1.5"><LockKeyhole className="h-3.5 w-3.5" aria-hidden /> Role-based access</span>
        <span className="inline-flex items-center gap-1.5"><Hash className="h-3.5 w-3.5" aria-hidden /> Built for Indian payroll</span>
      </div>
    </div>
  )
}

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
    <div className="flex min-h-screen bg-stone-50">
      <div className="relative flex w-full flex-col bg-white lg:w-[500px] lg:shrink-0 lg:border-r lg:border-stone-200">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-[radial-gradient(32rem_18rem_at_105%_-5%,rgba(5,150,105,0.06),transparent_65%)]"
        />

        <div className="relative mx-auto flex h-16 w-full max-w-md items-center justify-between px-6 sm:px-8">
          <WorkZenLogo onClick={onBack || (() => { if (typeof window !== "undefined") window.location.href = "/" })} />
          {onBack && (
            <button
              type="button"
              onClick={onBack}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-stone-500 transition-colors hover:text-stone-900"
            >
              <ArrowLeft className="h-3.5 w-3.5" aria-hidden />
              {backLabel}
            </button>
          )}
        </div>

        <div className="relative mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-6 py-8 sm:px-8">
          {children}
        </div>

        <div className="relative mx-auto w-full max-w-md px-6 py-4 text-center text-xs text-stone-400 sm:px-8">
          © {new Date().getFullYear()} WorkZen HR · Statutory Indian HRMS
        </div>
      </div>

      <LoginBrandPanel />
    </div>
  )
}
