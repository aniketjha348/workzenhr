"use client"

import { AlertTriangle, ArrowRight, Building2, Check, LockKeyhole, ShieldCheck, Smartphone } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { SplitAuthShell } from "@/components/hrms/auth/shared"
import type { UseLoginStateArgs } from "@/components/hrms/auth/login/login-state"
import { ADMIN_HOST, ROOT_DOMAIN, WWW_HOST, hostUrl } from "@/lib/host"
import { cn } from "@/lib/utils"

export function TenantNotFound({ navigate, workspaceSlug }: Pick<UseLoginStateArgs, "navigate" | "workspaceSlug">) {
    return (
      <SplitAuthShell onBack={() => navigate(hostUrl(WWW_HOST, "/login"))} backLabel="Find workspace">
        <div className="space-y-6 text-center py-6">
          <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-amber-50 ring-1 ring-amber-200">
            <Building2 className="h-7 w-7 text-amber-600" />
          </div>
          <div>
            <h1 className="text-2xl font-bold tracking-tight text-stone-900">Workspace not found</h1>
            <p className="mt-2 text-sm text-stone-600">
              We couldn&apos;t find an active workspace at{" "}
              <span className="font-mono font-medium text-stone-900">{workspaceSlug}.{ROOT_DOMAIN}</span>.
            </p>
          </div>
          <div className="space-y-3 pt-2">
            <Button
              onClick={() => navigate(hostUrl(WWW_HOST, "/login"))}
              className="h-10 w-full bg-emerald-700 hover:bg-emerald-800 text-white font-medium"
            >
              Find your workspace address <ArrowRight className="ml-2 h-4 w-4" />
            </Button>
            <Button
              variant="outline"
              onClick={() => navigate(hostUrl(WWW_HOST, "/signup"))}
              className="h-10 w-full border-stone-200 text-stone-700 hover:bg-stone-50"
            >
              Start a 14-day free trial
            </Button>
          </div>
        </div>
      </SplitAuthShell>
    )
}

export function TenantSuspended({ navigate, workspaceSlug }: Pick<UseLoginStateArgs, "navigate" | "workspaceSlug">) {
    return (
      <SplitAuthShell onBack={() => navigate(hostUrl(WWW_HOST, "/"))} backLabel="Back to home">
        <div className="space-y-6 text-center py-6">
          <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-rose-50 ring-1 ring-rose-200">
            <AlertTriangle className="h-7 w-7 text-rose-600" />
          </div>
          <div>
            <h1 className="text-2xl font-bold tracking-tight text-stone-900">Workspace Suspended</h1>
            <p className="mt-2 text-sm text-stone-600">
              The workspace at{" "}
              <span className="font-mono font-medium text-stone-900">{workspaceSlug}.{ROOT_DOMAIN}</span>{" "}
              has been suspended. Please contact your organization owner or WorkZen HR support to reactivate access.
            </p>
          </div>
          <Button
            onClick={() => navigate(hostUrl(WWW_HOST, "/"))}
            className="h-10 w-full bg-stone-900 hover:bg-stone-800 text-white font-medium"
          >
            Back to WorkZen HR
          </Button>
        </div>
      </SplitAuthShell>
    )
}

export function LoginHeader({
  isPlatform, isTenant, workspaceName, workspaceSlug, emailHint,
  authMethod, setAuthMethod, setEmail, setError, emailRef, navigate,
}: {
  isPlatform: boolean; isTenant: boolean; workspaceName: string | null; workspaceSlug?: string
  emailHint: string | null; authMethod: "password" | "otp"
  setAuthMethod: (m: "password" | "otp") => void; setEmail: (v: string) => void
  setError: (e: string | null) => void; emailRef: React.RefObject<HTMLInputElement | null>
  navigate: (to: string) => void
}) {
  return (
    <>
        {/* Workspace Brand Badge if on Tenant Host */}
        {isTenant ? (
          <div className="space-y-2">
            <div className="rounded-xl border border-stone-200 bg-stone-50/70 p-3.5 flex items-center gap-3">
              <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-700 text-sm font-bold text-white shadow-sm">
                {(workspaceName || workspaceSlug || "W")[0].toUpperCase()}
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-1.5">
                  <p className="truncate text-sm font-semibold text-stone-900">
                    {workspaceName || `${workspaceSlug} Workspace`}
                  </p>
                  <span className="inline-flex items-center rounded-full bg-emerald-100 px-1.5 py-0.2 text-[10px] font-semibold text-emerald-800">
                    Verified
                  </span>
                </div>
                <p className="truncate font-mono text-xs text-stone-500">{workspaceSlug}.{ROOT_DOMAIN}</p>
              </div>
            </div>

            {emailHint && (
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-900">
                <span>
                  Suggested account: <span className="font-mono font-semibold">{emailHint}</span>
                </span>
                <button
                  type="button"
                  onClick={() => { setAuthMethod("password"); setEmail(emailHint); setError(null); emailRef.current?.focus() }}
                  className="font-semibold text-emerald-700 underline underline-offset-2 hover:text-emerald-900"
                >
                  Use this email
                </button>
              </div>
            )}
          </div>
        ) : isPlatform ? (
          <div className="rounded-xl border border-stone-800 bg-zinc-900 p-3.5 flex items-center gap-3 text-white">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-600 text-white">
              <ShieldCheck className="h-5 w-5" />
            </span>
            <div>
              <p className="text-sm font-semibold text-white">Platform Administration</p>
              <p className="font-mono text-xs text-zinc-400">{ADMIN_HOST}</p>
            </div>
          </div>
        ) : null}

        <div>
          <h1 className="text-2xl font-bold tracking-tight text-stone-900">
            {isPlatform
              ? "Platform Administration"
              : isTenant
                ? `Sign in to ${workspaceName || workspaceSlug}`
                : "Sign in to WorkZen HR"}
          </h1>
          <p className="mt-1.5 text-sm text-stone-600">
            {isPlatform
              ? "Authorized platform personnel only. Access attempts are audit-logged."
              : isTenant
                ? "Enter your work credentials to access your dashboard and records."
                : "Enter your work email and password to access your workspace."}
          </p>
        </div>

        {/* Auth Method Tabs: Password vs OTP */}
        <div className="grid grid-cols-2 gap-1 rounded-lg border border-stone-200 bg-stone-100 p-1 text-xs font-medium text-stone-600">
          <button
            type="button"
            aria-pressed={authMethod === "password"}
            onClick={() => {
              setAuthMethod("password")
              setError(null)
            }}
            className={cn(
              "flex items-center justify-center gap-1.5 rounded-md py-1.5 transition-all",
              authMethod === "password"
                ? "bg-white text-stone-900 font-semibold shadow-xs"
                : "text-stone-600 hover:text-stone-900"
            )}
          >
            <LockKeyhole className="h-3.5 w-3.5 text-emerald-600" />
            Password
          </button>
          <button
            type="button"
            aria-pressed={authMethod === "otp"}
            onClick={() => {
              setAuthMethod("otp")
              setError(null)
            }}
            className={cn(
              "flex items-center justify-center gap-1.5 rounded-md py-1.5 transition-all",
              authMethod === "otp"
                ? "bg-white text-emerald-800 font-semibold shadow-xs"
                : "text-stone-600 hover:text-stone-900"
            )}
          >
            <Smartphone className="h-3.5 w-3.5 text-emerald-600" />
            OTP (Email / Mobile)
          </button>
        </div>
    </>
  )
}
