"use client"

import { useEffect } from "react"
import { Panel } from "@/components/hrms/primitives"

export default function GlobalError({
  error,
  reset,
}: {
  error: Error & { digest?: string }
  reset: () => void
}) {
  useEffect(() => {
    console.error("[WorkZenHR] fatal error", error)
  }, [error])

  return (
    <html lang="en">
      <body className="flex min-h-screen items-center justify-center bg-stone-50 p-4 font-sans text-stone-900 antialiased">
        <Panel className="w-full max-w-md p-8 text-center">
          <span className="mx-auto flex h-10 w-10 items-center justify-center rounded-lg bg-rose-50 text-sm font-semibold text-rose-700 ring-1 ring-inset ring-rose-600/20">
            !
          </span>
          <h1 className="mt-5 text-xl font-semibold tracking-tight">The app could not start</h1>
          <p className="mt-2 text-sm leading-relaxed text-stone-600">
            A critical error stopped this page from loading. Reloading is safe and will not change your data.
          </p>
          {error.digest && (
            <p className="mt-3 inline-block rounded border border-stone-200 bg-stone-50 px-2 py-1 font-mono text-[11px] text-stone-500">
              Reference {error.digest}
            </p>
          )}
          <button
            onClick={reset}
            className="mt-6 inline-flex h-10 items-center justify-center rounded-md bg-primary px-5 text-sm font-medium text-white transition-colors hover:bg-primary/90 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
          >
            Reload application
          </button>
        </Panel>
      </body>
    </html>
  )
}
