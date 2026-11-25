"use client"

import { useState } from "react"
import Link from "next/link"

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState("")
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    setMessage(null)
    try {
      const res = await fetch("/api/v1/auth/forgot-password", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ email }),
      })
      const data = await res.json().catch(() => ({}))
      if (!res.ok) setError(data?.message || data?.error || "Could not send the reset link. Try again.")
      else setMessage(data?.message || "If an account exists for that email, we've sent a reset link.")
    } catch {
      setError("Network error. Check your connection and try again.")
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-stone-50 px-4 py-12">
      <div className="w-full max-w-md rounded-xl border border-stone-200 bg-white p-8 shadow-sm">
        <h1 className="text-xl font-semibold text-stone-900">Reset your password</h1>
        <p className="mt-2 text-sm text-stone-600">
          Enter the email address you use for WorkZenHR. We&apos;ll email you a single-use link that expires in 60 minutes.
        </p>
        <form onSubmit={submit} className="mt-6 space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="email" className="text-xs font-semibold text-stone-700">Work email</label>
            <input
              id="email" type="email" required autoFocus value={email} onChange={(event) => setEmail(event.target.value)}
              placeholder="name@company.com" autoComplete="email"
              className="h-10 w-full rounded-md border border-stone-200 px-3 text-sm outline-none focus:border-emerald-600 focus:ring-1 focus:ring-emerald-600"
            />
          </div>
          {error && <p role="alert" className="rounded-lg bg-rose-50 p-3 text-xs text-rose-700 ring-1 ring-rose-200">{error}</p>}
          {message && <p role="status" className="rounded-lg bg-emerald-50 p-3 text-xs text-emerald-800 ring-1 ring-emerald-200">{message}</p>}
          <button
            type="submit" disabled={submitting}
            className="h-10 w-full rounded-md bg-emerald-700 text-sm font-medium text-white hover:bg-emerald-800 disabled:opacity-60"
          >
            {submitting ? "Sending…" : "Send reset link"}
          </button>
        </form>
        <Link href="/" className="mt-6 block text-center text-xs font-medium text-emerald-700 hover:underline">Back to sign in</Link>
      </div>
    </main>
  )
}
