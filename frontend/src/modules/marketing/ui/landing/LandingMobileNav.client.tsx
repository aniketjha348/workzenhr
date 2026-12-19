"use client";

// Mobile navigation for the server-rendered marketing pages. The SSR header
// keeps the desktop link row; below md the same links live in this sheet so
// phone visitors can navigate without scrolling to the footer.
import { useState } from "react";
import { Menu } from "lucide-react";
import { Button } from "@/components/ui/button";
import { LogoMark } from "@/components/shared/Logo";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
  SheetTrigger,
} from "@/components/ui/sheet";
import { LANDING_NAV } from "./landing-nav";

export function LandingMobileNav() {
  const [open, setOpen] = useState(false);
  return (
    <Sheet open={open} onOpenChange={setOpen}>
      <SheetTrigger asChild>
        <Button variant="ghost" size="icon" className="md:hidden" aria-label="Open navigation menu">
          <Menu className="h-5 w-5" aria-hidden="true" />
        </Button>
      </SheetTrigger>
      <SheetContent side="right" className="w-80">
        <SheetHeader>
          <SheetTitle>
            <span className="flex items-center gap-2.5">
              <LogoMark />
              <span>WorkZen</span>
            </span>
          </SheetTitle>
          <SheetDescription className="sr-only">Marketing navigation</SheetDescription>
        </SheetHeader>
        <nav aria-label="Marketing mobile" className="flex flex-col gap-1 px-4">
          {LANDING_NAV.map((item) => (
            <a
              key={item.href}
              href={item.href}
              onClick={() => setOpen(false)}
              className="rounded-lg px-3 py-2.5 text-left text-sm font-medium text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
            >
              {item.label}
            </a>
          ))}
        </nav>
        <div className="mt-auto flex flex-col gap-2 border-t p-4">
          <a
            href="/demo"
            onClick={() => setOpen(false)}
            className="inline-flex h-9 items-center justify-center rounded-md border border-input px-4 text-sm font-medium transition-colors hover:bg-accent"
          >
            Book a demo
          </a>
          <a
            href="/signup"
            onClick={() => setOpen(false)}
            className="inline-flex h-9 items-center justify-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90"
          >
            Start free
          </a>
        </div>
      </SheetContent>
    </Sheet>
  );
}
