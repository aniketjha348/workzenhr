"use client"

import { useEffect } from "react"
import Link from "next/link"
import { AlertTriangle, RefreshCw, ArrowLeft } from "lucide-react"

export default function ErrorBoundary({
  error,
  reset,
}: {
  error: Error & { digest?: string }
  reset: () => void
}) {
  useEffect(() => {
    // Surface the error in the browser console and server logs. No external
    // monitoring provider is wired up yet, so we do not claim otherwise.
    console.error("[WorkZenHR] route error", error)
  }, [error])

  return (
    <div className="flex min-h-screen items-center justify-center bg-stone-50 p-4">
      <div className="w-full max-w-md rounded-lg border border-stone-200 bg-white p-6 sm:p-8">
        <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-amber-50 text-amber-700 ring-1 ring-inset ring-amber-600/20">
          <AlertTriangle className="h-5 w-5" aria-hidden />
        </span>

        <h1 className="mt-5 text-xl font-semibold tracking-tight text-stone-900">This page didn&apos;t load</h1>
        <p className="mt-2 text-sm leading-relaxed text-stone-600">
          Something failed while rendering this view. Your data was not changed — retrying usually resolves it.
        </p>
        {error.digest && (
          <p className="mt-3 inline-block rounded border border-stone-200 bg-stone-50 px-2 py-1 font-mono text-[11px] text-stone-500">
            Reference {error.digest}
          </p>
        )}

        <div className="mt-6 flex flex-col gap-2 sm:flex-row">
          <button
            onClick={reset}
            className="inline-flex h-10 flex-1 items-center justify-center gap-2 rounded-md bg-emerald-700 px-4 text-sm font-medium text-white transition-colors hover:bg-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700 focus-visible:ring-offset-2"
          >
            <RefreshCw className="h-4 w-4" aria-hidden />
            Try again
          </button>
          <Link
            href="/"
            className="inline-flex h-10 flex-1 items-center justify-center gap-2 rounded-md border border-stone-300 bg-white px-4 text-sm font-medium text-stone-700 transition-colors hover:bg-stone-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700 focus-visible:ring-offset-2"
          >
            <ArrowLeft className="h-4 w-4" aria-hidden />
            Back to home
          </Link>
        </div>

        <p className="mt-6 border-t border-stone-100 pt-4 text-xs text-stone-500">
          Still blocked? Email{" "}
          <a href="mailto:support@workzenhr.in" className="font-medium text-emerald-700 hover:underline">
            support@workzenhr.in
          </a>{" "}
          with the reference above.
        </p>
      </div>
    </div>
  )
}
