import Link from "next/link"
import { ArrowRight, Home, Search } from "lucide-react"
import { WorkZenLogo } from "@/components/hrms/logo"

export default function NotFound() {
  return (
    <div className="min-h-screen bg-white text-stone-900">
      <header className="border-b border-stone-200">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <Link href="/" aria-label="WorkZenHR home">
            <WorkZenLogo />
          </Link>
          <Link href="/" className="text-sm font-medium text-emerald-700 hover:underline">
            ← Back to site
          </Link>
        </div>
      </header>

      <main className="mx-auto max-w-3xl px-4 py-24 text-center sm:px-6">
        <p className="text-xs font-semibold uppercase tracking-wider text-emerald-800">Error 404</p>
        <h1 className="mt-3 text-balance text-4xl font-semibold tracking-tight text-stone-900 sm:text-5xl">
          Page not found
        </h1>
        <p className="mx-auto mt-4 max-w-xl text-base leading-relaxed text-stone-600">
          The workspace or route you are looking for does not exist or has been relocated.
        </p>

        <div className="mt-10 flex flex-col items-center justify-center gap-3 sm:flex-row">
          <Link
            href="/"
            className="inline-flex h-11 items-center justify-center gap-2 rounded-md bg-emerald-800 px-6 text-sm font-medium text-white transition-colors hover:bg-emerald-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
          >
            <Home className="h-4 w-4" />
            Back to home
          </Link>
          <Link
            href="/finder"
            className="inline-flex h-11 items-center justify-center gap-2 rounded-md border border-stone-300 bg-white px-6 text-sm font-medium text-stone-700 transition-colors hover:bg-stone-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
          >
            <Search className="h-4 w-4" />
            Find workspace
          </Link>
        </div>

        <p className="mt-12 text-xs text-stone-500">
          Looking for something specific?{" "}
          <Link href="/features" className="font-medium text-emerald-700 hover:underline">
            Explore features
          </Link>{" "}
          or{" "}
          <Link href="/pricing" className="font-medium text-emerald-700 hover:underline">
            view pricing
          </Link>
          .
        </p>
      </main>

      <footer className="border-t border-stone-100 py-6 text-center text-xs text-stone-400">
        © {new Date().getFullYear()} WorkZenHR · Built in India
      </footer>
    </div>
  )
}