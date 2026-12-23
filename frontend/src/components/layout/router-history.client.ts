"use client";

import { useEffect, useState } from "react";
import { currentRoute, parseHash, toExternalPath, type RouteInfo } from "./router-core.client";

export function useRoute(): RouteInfo {
  const [route, setRoute] = useState<RouteInfo>(currentRoute);

  useEffect(() => {
    // Legacy hash URLs keep working: migrate `#/login` to `/login` once.
    if (window.location.hash.startsWith("#/")) {
      const legacy = parseHash(window.location.hash);
      const query = new URLSearchParams(legacy.query).toString();
      window.history.replaceState(null, "", toExternalPath(legacy.path) + (query ? `?${query}` : ""));
    }
    let prevPath: string | null = null;
    const update = () => {
      const next = currentRoute();
      setRoute(next);
      // Per-route document.title (ported from WorkZenHR web): keeps browser
      // tabs/history meaningful in the SPA. Marketing keeps the layout
      // default title (no mapping hit for "/" or unknown sections).
      const SECTION_TITLES: Record<string, string> = {
        dashboard: "Dashboard",
        ess: "My Workspace",
        employees: "Employees",
        organization: "Organization",
        lifecycle: "Onboarding & Exit",
        attendance: "Attendance",
        leave: "Leave",
        payroll: "Payroll",
        expenses: "Expenses",
        recruitment: "Recruitment",
        performance: "Performance",
        announcements: "Announcements",
        feed: "Team feed",
        surveys: "Surveys",
        inbox: "Inbox",
        account: "Account",
        documents: "Documents",
        assets: "Assets",
        letters: "Letters",
        helpdesk: "Helpdesk",
        polls: "Polls",
        notifications: "Notifications",
        reports: "Reports",
        settings: "Settings",
        login: "Sign in",
        "forgot-password": "Reset password",
        "reset-password": "Reset password",
        signup: "Create workspace",
        careers: "Careers",
        demo: "Book a demo",
        tenants: "Tenants",
        subscriptions: "Subscriptions",
        billing: "Billing",
        plans: "Plans",
        users: "Users",
        "audit-logs": "Audit Logs",
        monitoring: "Monitoring",
      };
      const [first, second] = next.segments;
      const label =
        SECTION_TITLES[second ?? ""] ??
        (first === "admin" ? SECTION_TITLES[second ?? ""] : undefined) ??
        SECTION_TITLES[first ?? ""];
      // Reset when no section matches: otherwise a title from the previous
      // route (e.g. "Sign in") survives navigation back to the marketing page.
      document.title = label ? `${label} · WorkZen HR` : "WorkZen HR";
      // On a real navigation (not the mount sync): reset scroll and move
      // focus to the page landmark so keyboard/screen-reader users land at
      // the top of the new page instead of mid-scroll on the old one.
      if (prevPath !== null && prevPath !== next.path) {
        window.scrollTo(0, 0);
        const main = document.getElementById("main-content");
        if (main) {
          main.setAttribute("tabindex", "-1");
          main.focus({ preventScroll: true });
        }
      }
      prevPath = next.path;
      // Canonicalize the visible URL (drop /app or /admin on subdomain hosts).
      const external = toExternalPath(next.path);
      if (external !== window.location.pathname) {
        window.history.replaceState(null, "", external + window.location.search);
      }
    };
    update();
    window.addEventListener("popstate", update);
    return () => window.removeEventListener("popstate", update);
  }, []);

  return route;
}
