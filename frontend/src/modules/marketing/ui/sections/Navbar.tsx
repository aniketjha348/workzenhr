"use client";

// Marketing navbar — sticky, transparent at the top of the page, gaining a
// blurred background and hairline border as soon as the page scrolls.
import { useEffect, useState } from "react";
import { Menu } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
  SheetTrigger,
} from "@/components/ui/sheet";
import { Link, navigate, scrollToSection } from "@/components/layout/router.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { cn } from "@/shared/utils/cn";
import { Logo } from "@/components/shared/Logo";
import { SignInMenu } from "./SignInMenu";

const NAV_LINKS = [
  { label: "Product", target: "product" },
  { label: "Solutions", target: "solutions" },
  { label: "Features", target: "features" },
  { label: "Pricing", target: "pricing" },
  { label: "Resources", target: "resources" },
] as const;

export function Navbar() {
  const [scrolled, setScrolled] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const me = useSessionStore((s) => s.me);
  const hasTenantSession = !!me && me.userType === "tenant" && !!me.tenant;

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  return (
    <header
      className={cn(
        "sticky top-0 z-(--layer-sticky) w-full transition-[background-color,border-color] duration-(--motion-duration-standard)",
        scrolled
          ? "border-b bg-background/80 shadow-sm backdrop-blur-xl"
          : "border-b border-transparent bg-transparent"
      )}
    >
      <nav
        aria-label="Main navigation"
        className="mx-auto flex h-16 w-full max-w-6xl items-center gap-4 px-4 sm:px-6 lg:px-8"
      >
        <Link
          to="/"
          aria-label="WorkZen HR — home"
          className="rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring"
        >
          <Logo />
        </Link>

        <div className="hidden flex-1 items-center justify-center gap-1 lg:flex">
          {NAV_LINKS.map((link) => (
            <a
              key={link.label}
              href={`#${link.target}`}
              onClick={(e) => {
                e.preventDefault();
                scrollToSection(link.target);
              }}
              className="rounded-md px-3 py-2 text-sm font-medium text-muted-foreground outline-none transition-colors hover:bg-accent/60 hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
            >
              {link.label}
            </a>
          ))}
        </div>

        <div className="ml-auto flex items-center gap-2">
          {hasTenantSession && (
            <Button
              variant="ghost"
              size="sm"
              className="hidden sm:inline-flex"
              onClick={() => navigate("/app")}
            >
              Open workspace
            </Button>
          )}
          <SignInMenu className="hidden sm:inline-flex" />
          <Button
            variant="ghost"
            size="sm"
            className="hidden sm:inline-flex"
            onClick={() => navigate("/demo")}
          >
            Book now
          </Button>
          <Button size="sm" className="hidden sm:inline-flex" onClick={() => navigate("/signup")}>
            Start free
          </Button>

          <Sheet open={menuOpen} onOpenChange={setMenuOpen}>
            <SheetTrigger asChild>
              <Button
                variant="ghost"
                size="icon"
                className="lg:hidden"
                aria-label="Open navigation menu"
              >
                <Menu className="h-5 w-5" aria-hidden="true" />
              </Button>
            </SheetTrigger>
            <SheetContent side="right" className="w-80">
              <SheetHeader>
                <SheetTitle>
                  <span className="flex items-center">
                    <Logo />
                  </span>
                </SheetTitle>
                <SheetDescription className="sr-only">Site navigation</SheetDescription>
              </SheetHeader>
              <nav aria-label="Mobile navigation" className="flex flex-col gap-1 px-4">
                {NAV_LINKS.map((link) => (
                  <a
                    key={link.label}
                    href={`#${link.target}`}
                    onClick={(e) => {
                      e.preventDefault();
                      setMenuOpen(false);
                      scrollToSection(link.target);
                    }}
                    className="rounded-lg px-3 py-2.5 text-left text-sm font-medium text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
                  >
                    {link.label}
                  </a>
                ))}
              </nav>
              <div className="mt-auto flex flex-col gap-2 border-t p-4">
                {hasTenantSession && (
                  <Button variant="outline" onClick={() => navigate("/app")}>
                    Open workspace
                  </Button>
                )}
                <SignInMenu variant="outline" size="default" className="w-full" />
                <Button variant="outline" onClick={() => navigate("/demo")}>Book now</Button>
                <Button onClick={() => navigate("/signup")}>Start free</Button>
              </div>
            </SheetContent>
          </Sheet>
        </div>
      </nav>
    </header>
  );
}
