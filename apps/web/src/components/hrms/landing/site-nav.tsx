import { Button } from "@/components/ui/button"
import { WorkZenLogo } from "@/components/hrms/logo"
import Link from "next/link"
import { cn } from "@/lib/utils"
import { ADMIN_HOST, hostUrl, tenantHost } from "@/lib/host"
import type { Session } from "@/components/hrms/app-root"
import { NAV_LINKS } from "./data-navigation"

export function SiteNav({
  navigate,
  session,
  scrolled,
  activeNav,
}: {
  navigate: (to: string) => void
  session: Session | null
  scrolled: boolean
  activeNav: string | null
}) {
  return (
    <header className="sticky top-0 z-50 w-full">
      <div className={cn(
        "mx-auto flex w-full items-center justify-between transition-all duration-300 ease-out",
        scrolled
          ? "mt-2 h-12 max-w-5xl rounded-full border border-stone-200 bg-white/95 px-4 shadow-[0_6px_24px_-12px_rgba(28,25,23,0.35)] backdrop-blur-md"
          : "h-16 max-w-6xl border-b border-transparent bg-white/85 px-4 backdrop-blur-sm sm:px-6"
      )}>
        <span className="shrink-0 lg:hidden"><WorkZenLogo onClick={() => navigate("/")} size="sm" showWordmark={false} /></span>
        <span className="hidden shrink-0 lg:block"><WorkZenLogo onClick={() => navigate("/")} size={scrolled ? "sm" : "md"} /></span>

        {/* Desktop Nav Links — centered, minimal, with one active underline */}
        <nav aria-label="Main" className="hidden items-center gap-1 lg:flex">
          {NAV_LINKS.map((link) => (
            <Link
              key={link.label}
              href={link.path}
              aria-current={activeNav === link.target ? "page" : undefined}
              className={cn(
                "relative px-2.5 py-2 text-[13px] font-medium tracking-tight transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
                activeNav === link.target ? "text-emerald-700" : "text-stone-600 hover:text-stone-900"
              )}
            >
              {link.label}
              {activeNav === link.target && (
                <span aria-hidden="true" className="absolute inset-x-1.5 -bottom-[1px] h-0.5 rounded-full bg-emerald-600" />
              )}
            </Link>
          ))}
        </nav>

        <div className="hidden shrink-0 items-center gap-2 lg:flex">
          {session?.authenticated && (
            <Button
              variant="ghost"
              size="sm"
              className="text-stone-700 hover:text-stone-900"
              onClick={() =>
                navigate(
                  session.surface === "platform"
                    ? hostUrl(ADMIN_HOST)
                    : hostUrl(tenantHost(session.tenant?.slug || ""))
                )
              }
            >
              Go to workspace
            </Button>
          )}
          <Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => navigate("/signup")}>Start free</Button>
        </div>

        {/* Mobile: compact links in a horizontal scroll row */}
        <nav aria-label="Mobile" className="custom-scrollbar ml-3 flex min-w-0 flex-1 items-stretch gap-3 overflow-x-auto px-1 py-1 lg:hidden [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
          {NAV_LINKS.map((link) => (
            <Link
              key={link.label}
              href={link.path}
              aria-current={activeNav === link.target ? "page" : undefined}
              className={cn(
                "relative flex shrink-0 items-center whitespace-nowrap py-2 text-[12px] font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600",
                activeNav === link.target ? "text-emerald-700" : "text-stone-500"
              )}
            >
              {link.label}
              {activeNav === link.target && (
                <span aria-hidden="true" className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-emerald-600" />
              )}
            </Link>
          ))}
        </nav>

        <Button size="sm" className="ml-2 hidden shrink-0 bg-emerald-700 hover:bg-emerald-800 sm:inline-flex lg:hidden" onClick={() => navigate("/signup")}>Start free</Button>
      </div>


    </header>
  )
}
