"use client";

// Bridge for the server-rendered marketing home. The restored marketing
// sections (Navbar, Hero, Pricing, ...) navigate with the legacy SPA router
// helper `navigate()`, which does history.pushState and dispatches a
// synthetic "popstate" event. Inside /spa the AppRoot router listens for
// that event and renders the target route. This page has no AppRoot, so
// this bridge listens for the same event and completes the navigation
// through the Next.js router instead — no full document reload, and Back
// restores this page from the router cache with its scroll position intact.
import { useEffect } from "react";
import { useRouter } from "next/navigation";

export function HomeSpaBridge() {
  const router = useRouter();

  useEffect(() => {
    const onPopState = () => {
      const { pathname, search } = window.location;
      // Back/forward to "/" is handled by the Next router itself (cache
      // restore); intercepting it here would cause a redundant push.
      if (pathname === "/") return;
      router.push(`${pathname}${search}`);
    };
    window.addEventListener("popstate", onPopState);
    return () => window.removeEventListener("popstate", onPopState);
  }, [router]);

  return null;
}
