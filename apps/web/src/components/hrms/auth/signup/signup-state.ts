"use client"

import { useEffect, useState } from "react"
import { toast } from "sonner"
import { api, ApiClientError, mutate } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { tenantHost } from "@/lib/host"

export interface UseSignupStateArgs { navigate: (to: string) => void }

export function useSignupState({ navigate }: UseSignupStateArgs) {
  const [step, setStep] = useState<1 | 2 | 3>(1)
  const [planCode, setPlanCode] = useState(() => {
    if (typeof window !== "undefined") {
      const fromHash = new URLSearchParams(window.location.hash.split("?")[1] || "").get("plan")
      const fromSearch = new URLSearchParams(window.location.search).get("plan")
      const p = fromHash || fromSearch
      if (p && ["STARTER", "PROFESSIONAL", "BUSINESS"].includes(p)) return p
    }
    return "STARTER"
  })
  const [orgName, setOrgName] = useState("")
  const [slug, setSlug] = useState("")
  const [slugTouched, setSlugTouched] = useState(false)
  const [industry, setIndustry] = useState("IT & Software Development")
  const [companySize, setCompanySize] = useState("16-50 employees")

  // Contact & Lead Intelligence
  const [ownerName, setOwnerName] = useState("")
  const [email, setEmail] = useState("")
  const [phone, setPhone] = useState("")
  const [primaryFocus, setPrimaryFocus] = useState("All-in-One HRMS Suite")

  // Security & Preferences
  const [password, setPassword] = useState("")
  const [showPassword, setShowPassword] = useState(false)
  const [slugState, setSlugState] = useState<{
    checking: boolean
    available: boolean | null
    error: string | null
    subdomain?: string
  }>({ checking: false, available: null, error: null })
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // Direct change handler that keeps slug in sync until user manually touches slug
  const handleOrgNameChange = (val: string) => {
    setOrgName(val)
    if (!slugTouched) {
      const s = val
        .toLowerCase()
        .trim()
        .replace(/[^a-z0-9]+/g, "-")
        .replace(/^-+|-+$/g, "")
        .slice(0, 30)
      setSlug(s)
    }
  }

  // Debounced live slug check
  useEffect(() => {
    if (!slug) return
    void Promise.resolve().then(() => setSlugState({ checking: true, available: null, error: null }))
    const t = setTimeout(async () => {
      try {
        const res = await api<{ available: boolean; error: string | null; subdomain?: string }>(
          `/api/v1/auth/slugs/${encodeURIComponent(slug)}`
        )
        setSlugState({
          checking: false,
          available: res.available,
          error: res.error,
          subdomain: res.subdomain,
        })
      } catch {
        setSlugState({ checking: false, available: null, error: "Could not verify subdomain" })
      }
    }, 350)
    return () => clearTimeout(t)
  }, [slug])

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    if (slugState.available === false) {
      setError(slugState.error || "Please choose an available subdomain")
      return
    }
    if (!phone.trim()) {
      setError("Please provide your contact phone number for workspace onboarding")
      return
    }
    setSubmitting(true)
    try {
      const res = await mutate<{ ok: boolean; slug: string; workspaceUrl: string; redirect: string }>(
        "/api/v1/auth/signup",
        "POST",
        {
          orgName,
          slug,
          ownerName,
          email,
          phone,
          industry,
          companySize,
          primaryFocus,
          password,
          planCode,
        }
      )
      toast.success(`Workspace provisioned at ${res.workspaceUrl}`)
      await useSessionStore.getState().load()
      navigate(res.redirect || tenantHost(res.slug))
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Workspace provisioning failed")
      setSubmitting(false)
    }
  }

  const slugOk = slugState.available === true && /^[a-z0-9][a-z0-9-]{1,29}$/.test(slug)

  return {
    step, setStep, planCode, setPlanCode, orgName, setOrgName, slug, setSlug, slugTouched, setSlugTouched,
    industry, setIndustry, companySize, setCompanySize, ownerName, setOwnerName, email, setEmail,
    phone, setPhone, primaryFocus, setPrimaryFocus, password, setPassword, showPassword, setShowPassword,
    slugState, submitting, error, setError, handleOrgNameChange, submit, slugOk,
  }
}
