"use client"

import { useEffect, useRef, useState } from "react"
import { toast } from "sonner"
import { api, ApiClientError } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"

export type LoginMode = "platform" | "tenant" | "universal"

export interface UseLoginStateArgs {
  navigate: (to: string) => void
  mode: LoginMode
  workspaceSlug?: string
}

export function useLoginState({ navigate, mode, workspaceSlug }: UseLoginStateArgs) {
  const [authMethod, setAuthMethod] = useState<"password" | "otp">("password")
  
  // Password state
  const [email, setEmail] = useState("")
  const [password, setPassword] = useState("")
  const [showPassword, setShowPassword] = useState(false)
  // Universal sign-in runs on the marketing host: platform admins sign in by
  // email alone, tenant users must name their workspace (the server refuses to
  // scan every tenant by email).
  const [universalWorkspace, setUniversalWorkspace] = useState("")

  // OTP state
  const [otpIdentifier, setOtpIdentifier] = useState("")
  const [otpSent, setOtpSent] = useState(false)
  const [otpCode, setOtpCode] = useState("")
  const [otpDestination, setOtpDestination] = useState<string | null>(null)
  const [simulatedOtp, setSimulatedOtp] = useState<string | null>(null)
  const [otpCountdown, setOtpCountdown] = useState(0)

  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [workspaceName, setWorkspaceName] = useState<string | null>(null)
  const [emailHint, setEmailHint] = useState<string | null>(null)
  const emailRef = useRef<HTMLInputElement | null>(null)

  const isPlatform = mode === "platform"
  const isTenant = mode === "tenant" && !!workspaceSlug
  const isUniversal = !isPlatform && !isTenant
  const isProduction = process.env.NODE_ENV === "production" && process.env.NEXT_PUBLIC_OTP_DEMO_MODE !== "true"

  const [tenantResolution, setTenantResolution] = useState<{
    loaded: boolean
    exists: boolean
    status: string | null
    name: string | null
  }>({
    loaded: !isTenant || !workspaceSlug,
    exists: true,
    status: null,
    name: null,
  })

  // Resolve display name and existence for the tenant workspace
  useEffect(() => {
    if (!isTenant || !workspaceSlug) return
    let active = true
    api<{ available: boolean; workspaceName: string | null; workspaceStatus: string | null; emailHint?: string | null }>(
      `/api/v1/auth/slugs/${encodeURIComponent(workspaceSlug)}`
    )
      .then((r) => {
        if (!active) return
        if (r.available) {
          // Slug is available -> meaning workspace does NOT exist
          setTenantResolution({ loaded: true, exists: false, status: null, name: null })
        } else {
          setTenantResolution({
            loaded: true,
            exists: true,
            status: r.workspaceStatus,
            name: r.workspaceName,
          })
          if (r.workspaceName) setWorkspaceName(r.workspaceName)
          if (isTenant && r.emailHint) setEmailHint(r.emailHint)
        }
      })
      .catch(() => {
        if (active) setTenantResolution({ loaded: true, exists: true, status: null, name: null })
      })
    return () => {
      active = false
    }
  }, [isTenant, workspaceSlug])

  // Countdown timer for resending OTP
  useEffect(() => {
    if (otpCountdown <= 0) return
    const timer = setInterval(() => setOtpCountdown((c) => Math.max(0, c - 1)), 1000)
    return () => clearInterval(timer)
  }, [otpCountdown])

  // The identifier alone decides the delivery channel — never the user.
  const otpChannel: "email" | "sms" = otpIdentifier.includes("@") ? "email" : "sms"

  // Password sign-in handler
  const submitPassword = async (e?: React.FormEvent) => {
    e?.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const res = await api<{ redirect: string }>("/api/v1/auth/login", {
        method: "POST",
        // Universal sign-in omits `mode`: the server accepts only platform|tenant.
        json: {
          ...(mode === "universal" ? {} : { mode }),
          email, password,
          ...(mode === "universal" && universalWorkspace.trim() ? { workspace: universalWorkspace.trim() } : {}),
        },
      })
      toast.success("Welcome back")
      await useSessionStore.getState().load()
      navigate(res.redirect)
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Invalid email or password"
      setError(msg)
    } finally {
      setSubmitting(false)
    }
  }

  // Send OTP handler
  const handleSendOtp = async (e?: React.FormEvent) => {
    e?.preventDefault()
    const clean = otpIdentifier.trim()
    if (!clean) {
      setError("Please enter your work email or 10-digit mobile number")
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      const res = await api<{
        ok: boolean
        channel: "email" | "sms"
        destination: string
        simulatedOtp?: string
        expiresInSeconds: number
        message: string
      }>("/api/v1/auth/otp/send", {
        method: "POST",
        json: {
          identifier: clean,
          workspace: workspaceSlug || (isUniversal ? universalWorkspace.trim() || undefined : undefined),
        },
      })
      setOtpSent(true)
      setOtpDestination(res.destination)
      if (res.simulatedOtp) {
        setSimulatedOtp(res.simulatedOtp)
      }
      setOtpCountdown(60)
      toast.success(res.message || `OTP sent to ${res.destination}`)
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Could not send OTP. Please check your credentials."
      setError(msg)
    } finally {
      setSubmitting(false)
    }
  }

  // Verify OTP handler
  const handleVerifyOtp = async (e?: React.FormEvent) => {
    e?.preventDefault()
    const cleanCode = otpCode.trim()
    if (!cleanCode || cleanCode.length < 6) {
      setError("Please enter the complete 6-digit OTP code")
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      const res = await api<{
        ok: boolean
        redirect: string
      }>("/api/v1/auth/otp/verify", {
        method: "POST",
        json: {
          identifier: otpIdentifier.trim(),
          code: cleanCode,
          workspace: workspaceSlug || (isUniversal ? universalWorkspace.trim() || undefined : undefined),
        },
      })
      toast.success("Authentication successful! Welcome back.")
      await useSessionStore.getState().load()
      navigate(res.redirect)
    } catch (err) {
      const msg = err instanceof ApiClientError ? err.message : "Invalid or expired OTP code"
      setError(msg)
    } finally {
      setSubmitting(false)
    }
  }

  return {
    authMethod, setAuthMethod,
    email, setEmail, password, setPassword, showPassword, setShowPassword,
    universalWorkspace, setUniversalWorkspace,
    otpIdentifier, setOtpIdentifier, otpChannel, otpSent, setOtpSent, otpCode, setOtpCode,
    otpDestination, simulatedOtp, otpCountdown,
    submitting, error, setError, workspaceName, emailHint, emailRef,
    isPlatform, isTenant, isUniversal, isProduction, tenantResolution,
    submitPassword, handleSendOtp, handleVerifyOtp,
  }
}
