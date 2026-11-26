import { Button } from "@/components/ui/button"
import { WorkZenLogo } from "@/components/hrms/logo"
import Link from "next/link"
import { cn } from "@/lib/utils"

import { NAV_LINKS } from "./data-navigation"

export function SiteNav({
  navigate,
  scrolled,
  activeNav,
}: {
  navigate: (to: string) => void
  scrolled: boolean
  activeNav: string | null
}) {
  return (
    <header className="sticky top-0 z-50 w-full">
      <div
        className={cn(
          "mx-auto flex w-full items-center justify-between transition-[background-color,box-shadow,border-color,backdrop-filter] duration-300 ease-out",
          scrolled
            ? "h-16 max-w-6xl border-b border-stone-200 bg-white/95 px-4 shadow-sm backdrop-blur-md sm:px-6"
            : "h-16 max-w-6xl border-b border-stone-100 bg-white/90 px-4 backdrop-blur-sm sm:px-6"
        )}
      >
        <span className="shrink-0 lg:hidden">
          <WorkZenLogo onClick={() => navigate("/")} size="sm" showWordmark={false} />
        </span>
        <span className="hidden shrink-0 lg:block">
          <WorkZenLogo onClick={() => navigate("/")} size={scrolled ? "sm" : "md"} />
        </span>

        {/* Desktop Nav Links */}
        <nav aria-label="Main" className="hidden items-center gap-1 lg:flex">
          {NAV_LINKS.map((link) => (
            <Link
              key={link.label}
              href={link.path}
              onClick={(e) => {
                e.preventDefault()
                navigate(link.path)
              }}
              aria-current={activeNav === link.target ? "page" : undefined}
              className={cn(
                "relative px-3 py-2 text-[13px] font-medium tracking-tight transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                activeNav === link.target ? "text-emerald-800" : "text-stone-600 hover:text-stone-900"
              )}
            >
              {link.label}
              {activeNav === link.target && (
                <span aria-hidden="true" className="absolute inset-x-2 -bottom-[1px] h-0.5 rounded-full bg-emerald-700" />
              )}
            </Link>
          ))}
        </nav>

        <div className="hidden shrink-0 items-center gap-4 lg:flex">
          <Link
            href="/finder"
            className="text-[13px] font-medium text-stone-600 hover:text-stone-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
          >
            Sign in
          </Link>
          <Button
            size="sm"
            className="bg-emerald-800 px-4 text-white hover:bg-emerald-900"
            onClick={() => navigate("/signup?plan=STARTER")}
          >
            Create free workspace
          </Button>
        </div>

        {/* Mobile: compact links in a horizontal scroll row */}
        <span aria-hidden="true" className="ml-2 shrink-0 text-[11px] text-stone-400 lg:hidden">Swipe →</span>
        <nav
          aria-label="Mobile"
          className="custom-scrollbar ml-3 flex min-w-0 flex-1 items-stretch gap-3 overflow-x-auto px-1 py-1 lg:hidden"
        >
          <Link
            href="/finder"
            className="flex shrink-0 items-center whitespace-nowrap py-2 text-[12px] font-medium text-stone-500 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
          >
            Sign in
          </Link>
          {NAV_LINKS.map((link) => (
            <Link
              key={link.label}
              href={link.path}
              onClick={(e) => {
                e.preventDefault()
                navigate(link.path)
              }}
              aria-current={activeNav === link.target ? "page" : undefined}
              className={cn(
                "relative flex shrink-0 items-center whitespace-nowrap py-2 text-[12px] font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                activeNav === link.target ? "text-emerald-800" : "text-stone-500"
              )}
            >
              {link.label}
              {activeNav === link.target && (
                <span aria-hidden="true" className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-emerald-700" />
              )}
            </Link>
          ))}
        </nav>

        <Button
          size="sm"
          className="ml-2 shrink-0 bg-emerald-800 text-white hover:bg-emerald-900 lg:hidden"
          onClick={() => navigate("/signup?plan=STARTER")}
        >
          Create free workspace
        </Button>
      </div>
    </header>
  )
}
