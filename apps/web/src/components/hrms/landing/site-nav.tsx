import { Button } from "@/components/ui/button"
import { WorkZenLogo } from "@/components/hrms/logo"
import Link from "next/link"
import { cn } from "@/lib/utils"

import { NAV_LINKS } from "./data-navigation"

export function SiteNav({
  navigate,
  scrolled,
  activeNav,
  openDemo,
}: {
  navigate: (to: string) => void
  scrolled: boolean
  activeNav: string | null
  openDemo: () => void
}) {
  return (
    <header className={cn("sticky top-0 z-50 w-full", !scrolled && "bg-[#0b1714]")}>
      <div
        className={cn(
          "mx-auto flex w-full items-center justify-between transition-[background-color,box-shadow,border-color,backdrop-filter] duration-300 ease-out",
          scrolled
            ? "h-16 max-w-6xl border-b border-stone-200 bg-white/95 px-4 shadow-sm backdrop-blur-md sm:px-6"
            : "h-16 max-w-full border-b border-white/10 bg-[#0b1714]/95 px-4 backdrop-blur-md sm:px-8 lg:px-12"
        )}
      >
        <span className="shrink-0 lg:hidden">
          <WorkZenLogo onClick={() => navigate("/")} size="sm" dark={!scrolled} />
        </span>
        <span className="hidden shrink-0 lg:block">
          <WorkZenLogo onClick={() => navigate("/")} size={scrolled ? "sm" : "md"} dark={!scrolled} />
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
                activeNav === link.target ? "text-emerald-300" : "text-stone-300 hover:text-white"
              )}
            >
              {link.label}
              {activeNav === link.target && (
                <span aria-hidden="true" className="absolute inset-x-2 -bottom-[1px] h-0.5 rounded-full bg-emerald-700" />
              )}
            </Link>
          ))}
        </nav>

        <div className="hidden shrink-0 items-center lg:flex">
          <Button
            size="sm"
            className="bg-emerald-300 px-4 font-semibold text-emerald-950 hover:bg-emerald-200"
            onClick={openDemo}
          >
            Book now
          </Button>
        </div>

        {/* Mobile: compact links in a horizontal scroll row. The CTA moves to
            its own row below 420px so it cannot clip the last nav label. */}
        <nav
          aria-label="Mobile"
          className="custom-scrollbar ml-2 flex min-w-0 flex-1 items-stretch gap-4 overflow-x-auto px-1 py-1 max-[419px]:hidden lg:hidden"
        >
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
                activeNav === link.target ? "text-emerald-300" : "text-stone-300"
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
          className="ml-2 shrink-0 bg-emerald-300 font-semibold text-emerald-950 hover:bg-emerald-200 max-[419px]:hidden lg:hidden"
          onClick={openDemo}
        >
          Book now
        </Button>
      </div>
      <div className={cn("flex items-center justify-between gap-3 border-t px-4 py-2 backdrop-blur-md min-[420px]:hidden", scrolled ? "border-stone-200 bg-white/95" : "border-white/10 bg-[#0b1714]/95")}>
        <nav
          aria-label="Mobile compact"
          className="custom-scrollbar flex min-w-0 flex-1 items-stretch gap-4 overflow-x-auto px-1 py-1"
        >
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
                "relative flex shrink-0 items-center whitespace-nowrap py-1 text-[12px] font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                activeNav === link.target ? "text-emerald-300" : "text-stone-300"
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
          className="shrink-0 bg-emerald-300 font-semibold text-emerald-950 hover:bg-emerald-200"
          onClick={openDemo}
        >
          Book now
        </Button>
      </div>
    </header>
  )
}
