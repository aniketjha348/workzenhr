"use client"

import { Suspense, useState } from "react"
import Link from "next/link"
import { useSearchParams } from "next/navigation"

function AcceptInviteForm() {
  const params = useSearchParams()
  const token = params.get("token") || ""
  const [password, setPassword] = useState("")
  const [confirm, setConfirm] = useState("")
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    if (password !== confirm) {
      setError("Passwords do not match")
      return
    }
    setSubmitting(true)
    try {
      const res = await fetch("/api/v1/auth/invite/accept", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ token, newPassword: password }),
      })
      const data = await res.json().catch(() => ({}))
      if (!res.ok) setError(data?.message || data?.error || "This invitation is invalid or has expired.")
      else setDone(data?.message || "Password set. You can now sign in.")
    } catch {
      setError("Network error. Check your connection and try again.")
    } finally {
      setSubmitting(false)
    }
  }

  if (!token) {
    return (
      <div className="w-full max-w-md rounded-xl border border-stone-200 bg-white p-8 shadow-sm">
        <h1 className="text-xl font-semibold text-stone-900">Invitation link missing</h1>
        <p className="mt-2 text-sm text-stone-600">Open the invitation link from your email, or ask your workspace admin to resend it.</p>
      </div>
    )
  }

  return (
    <div className="w-full max-w-md rounded-xl border border-stone-200 bg-white p-8 shadow-sm">
      <h1 className="text-xl font-semibold text-stone-900">Join your workspace</h1>
      {done ? (
        <>
          <p role="status" className="mt-4 rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800 ring-1 ring-emerald-200">{done}</p>
          <Link href="/" className="mt-6 block text-center text-sm font-medium text-emerald-700 hover:underline">Go to sign in</Link>
        </>
      ) : (
        <form onSubmit={submit} className="mt-6 space-y-4">
          <p className="text-sm text-stone-600">Set a password for your account. You&apos;ll use it to sign in to your workspace.</p>
          <div className="space-y-1.5">
            <label htmlFor="password" className="text-xs font-semibold text-stone-700">Password</label>
            <input
              id="password" type="password" required autoFocus minLength={8} value={password} onChange={(event) => setPassword(event.target.value)}
              autoComplete="new-password" placeholder="At least 8 characters"
              className="h-10 w-full rounded-md border border-stone-200 px-3 text-sm outline-none focus:border-emerald-600 focus:ring-1 focus:ring-emerald-600"
            />
          </div>
          <div className="space-y-1.5">
            <label htmlFor="confirm" className="text-xs font-semibold text-stone-700">Confirm password</label>
            <input
              id="confirm" type="password" required minLength={8} value={confirm} onChange={(event) => setConfirm(event.target.value)}
              autoComplete="new-password"
              className="h-10 w-full rounded-md border border-stone-200 px-3 text-sm outline-none focus:border-emerald-600 focus:ring-1 focus:ring-emerald-600"
            />
          </div>
          {error && <p role="alert" className="rounded-lg bg-rose-50 p-3 text-xs text-rose-700 ring-1 ring-rose-200">{error}</p>}
          <button type="submit" disabled={submitting} className="h-10 w-full rounded-md bg-emerald-700 text-sm font-medium text-white hover:bg-emerald-800 disabled:opacity-60">
            {submitting ? "Setting password…" : "Accept invitation"}
          </button>
        </form>
      )}
    </div>
  )
}

export default function AcceptInvitePage() {
  return (
    <main className="flex min-h-screen items-center justify-center bg-stone-50 px-4 py-12">
      <Suspense fallback={<div className="text-sm text-stone-500">Loading…</div>}>
        <AcceptInviteForm />
      </Suspense>
    </main>
  )
}
