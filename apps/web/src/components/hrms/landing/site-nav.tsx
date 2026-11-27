import { useState } from "react"
import { Menu, X } from "lucide-react"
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
  const [mobileOpen, setMobileOpen] = useState(false)

  const goToSection = (event: React.MouseEvent<HTMLAnchorElement>, path: string) => {
    event.preventDefault()
    setMobileOpen(false)
    const id = path.replace(/^#/, "")
    const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    document.getElementById(id)?.scrollIntoView({
      behavior: reduceMotion ? "auto" : "smooth",
      block: "start",
    })
  }

  return (
    <header className="sticky top-0 z-50 w-full">
      {/* Fixed-height wrapper reserves the bar's space. The bar can morph
          between states without shifting anything below the header. */}
      <div className="flex h-14 w-full items-center sm:h-16">
        <div
          className={cn(
            "mx-auto flex w-full items-center justify-between transition-[max-width,padding,border-radius,height,box-shadow] duration-300 ease-out",
            scrolled
              ? "nav-pill h-12 max-w-4xl rounded-full px-3.5 sm:px-4"
              : "glass-nav h-14 max-w-full rounded-none border-b-0 px-4 sm:h-16 sm:px-8 lg:px-12"
          )}
        >
          <span className="shrink-0 lg:hidden">
            <WorkZenLogo onClick={() => navigate("/")} size="sm" />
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
                onClick={(e) => goToSection(e, link.path)}
                aria-current={activeNav === link.target ? "location" : undefined}
                className={cn(
                  "relative rounded-full px-3 py-2 text-[13px] font-medium tracking-tight transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700",
                  activeNav === link.target ? "bg-emerald-50 text-emerald-800" : "text-stone-600 hover:bg-stone-100/70 hover:text-stone-900"
                )}
              >
                {link.label}
                {scrolled && activeNav === link.target && (
                  <span aria-hidden="true" className="absolute inset-x-2 -bottom-[1px] h-0.5 rounded-full bg-emerald-700" />
                )}
              </Link>
            ))}
          </nav>

          <div className="hidden shrink-0 items-center lg:flex">
            <Button
              size="sm"
              className="marketing-primary rounded-full px-4"
              onClick={openDemo}
            >
              Book now
            </Button>
          </div>

          {/* Mobile / Tablet Compact Actions + Menu Toggle */}
          <div className="flex items-center gap-2 lg:hidden">
            <Button
              size="sm"
              className="marketing-primary h-8 rounded-full px-3.5 text-xs"
              onClick={openDemo}
            >
              Book now
            </Button>
            <button
              type="button"
              onClick={() => setMobileOpen((v) => !v)}
              aria-expanded={mobileOpen}
              aria-label={mobileOpen ? "Close menu" : "Open menu"}
              className="inline-flex h-9 w-9 items-center justify-center rounded-full text-stone-700 transition-colors hover:bg-stone-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-700"
            >
              {mobileOpen ? <X className="h-5 w-5" aria-hidden="true" /> : <Menu className="h-5 w-5" aria-hidden="true" />}
            </button>
          </div>
        </div>
      </div>

      {/* Mobile / Tablet Dropdown Menu */}
      {mobileOpen && (
        <nav
          aria-label="Mobile"
          className="mx-3 mt-2 rounded-2xl border border-[#e9e7df] bg-white/95 p-3 shadow-lg backdrop-blur-md lg:hidden"
        >
          <div className="grid gap-1">
            {NAV_LINKS.map((link) => (
              <Link
                key={link.label}
                href={link.path}
                onClick={(e) => goToSection(e, link.path)}
                aria-current={activeNav === link.target ? "location" : undefined}
                className={cn(
                  "flex items-center justify-between rounded-xl px-3 py-2.5 text-sm font-medium transition-colors",
                  activeNav === link.target
                    ? "bg-emerald-50 text-emerald-800"
                    : "text-stone-700 hover:bg-stone-50"
                )}
              >
                {link.label}
              </Link>
            ))}
          </div>
          <div className="mt-3 border-t border-stone-100 pt-3">
            <Link
              href="/signup?plan=STARTER"
              onClick={() => setMobileOpen(false)}
              className="marketing-primary flex h-10 w-full items-center justify-center rounded-full bg-[#205f50] text-sm font-medium text-white hover:bg-[#174b3f]"
            >
              Create your workspace
            </Link>
          </div>
        </nav>
      )}
    </header>
  )
}
