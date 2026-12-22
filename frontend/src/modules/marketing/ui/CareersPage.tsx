"use client";

// Public careers page (#/careers, #/careers/{slug}) — a candidate-facing
// storefront for tenant job openings. Visitors resolve a company by its
// workspace slug (deep link, ?tenant= query or live search), browse its OPEN
// roles and apply without an account; applications land in the tenant's
// recruitment pipeline through the public careers API.

import { useCallback, useEffect, useRef, useState } from "react";
import { ArrowLeft } from "lucide-react";
import { toast } from "sonner";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { publicErrorMessage } from "@/shared/utils/public-error-copy";
import { navigate, type RouteInfo } from "@/components/layout/router.client";
import type { CareersJob, LookupState } from "./careers-types";
import { ApplyDialog } from "./sections/CareersApplyDialog";
import { CareersCompanyLookup, CareersHero, CareersOpenRoles } from "./sections/CareersSections";

interface CareersApiEnvelope {
  tenant?: { name?: unknown; slug?: unknown };
  rows?: unknown[];
}

/** Defensive mapping of an API row into the shape this page renders. */
function normalizeJob(row: unknown): CareersJob | null {
  if (!row || typeof row !== "object") return null;
  const job = row as Partial<Record<keyof CareersJob, unknown>>;
  if (typeof job.id !== "string" || typeof job.title !== "string") return null;
  return {
    id: job.id,
    title: job.title,
    department: typeof job.department === "string" ? job.department : null,
    location: typeof job.location === "string" ? job.location : null,
    employmentType: typeof job.employmentType === "string" ? job.employmentType : "FULL_TIME",
    workMode: typeof job.workMode === "string" ? job.workMode : "ONSITE",
    description: typeof job.description === "string" ? job.description : null,
    postedAt: typeof job.postedAt === "string" ? job.postedAt : "",
  };
}

export function CareersPage({ route }: { route: RouteInfo }) {
  const slugFromRoute = (route.segments[1] ?? route.query.tenant ?? "").trim().toLowerCase();

  const [input, setInput] = useState(slugFromRoute);
  const [state, setState] = useState<LookupState>(
    slugFromRoute ? { kind: "searching" } : { kind: "idle" }
  );
  const [applyJob, setApplyJob] = useState<CareersJob | null>(null);

  // Guards: resolvedSlug tracks the slug the URL currently reflects (state,
  // so the render-phase reset below can clear it); requestSeq discards
  // out-of-order lookup responses while typing.
  const [resolvedSlug, setResolvedSlug] = useState<string | null>(null);
  const requestSeq = useRef(0);

  // Fetch + apply a lookup result. Never sets state synchronously, so it is
  // safe to start from both event handlers and effects; requestSeq discards
  // out-of-order responses while the visitor keeps typing.
  const runLookup = useCallback(async (clean: string, seq: number) => {
    try {
      const res = await api.get<CareersApiEnvelope>(
        `/api/v1/public/careers?tenant=${encodeURIComponent(clean)}`
      );
      if (seq !== requestSeq.current) return;
      const company =
        typeof res.tenant?.name === "string" && res.tenant.name ? res.tenant.name : clean;
      const jobs = (res.rows ?? []).map(normalizeJob).filter((j): j is CareersJob => j !== null);
      setResolvedSlug(clean);
      setState({ kind: "found", company, slug: clean, jobs });
      // Keep the resolved company addressable — the link can be shared onward.
      navigate(`/careers/${clean}`, { replace: true });
    } catch (err) {
      if (seq !== requestSeq.current) return;
      if (err instanceof ApiClientError && err.status === 404) {
        setState({ kind: "notfound" });
        return;
      }
      toast.error(
        publicErrorMessage(err, "We couldn't load this careers page. Please try again in a moment.")
      );
      setState({ kind: "idle" });
    }
  }, []);

  // Interactive entry point (form submit, debounced typing) — flips the UI
  // into its loading state first.
  const lookup = useCallback(
    (slug: string) => {
      const clean = slug.trim().toLowerCase();
      if (clean.length < 3) return;
      const seq = ++requestSeq.current;
      setState({ kind: "searching" });
      return runLookup(clean, seq);
    },
    [runLookup]
  );

  // Route slug tracking — the documented "adjust state when a prop changes"
  // render pattern (same idea as app-root's mounted flag): deep links
  // (#/careers/acme) and ?tenant= links sync the input and enter the loading
  // state, while navigating back to bare #/careers returns to discovery.
  const [lastRouteSlug, setLastRouteSlug] = useState(slugFromRoute);
  if (slugFromRoute !== lastRouteSlug) {
    setLastRouteSlug(slugFromRoute);
    if (slugFromRoute) {
      setInput(slugFromRoute);
      if (slugFromRoute !== resolvedSlug) setState({ kind: "searching" });
    } else {
      setInput("");
      setState({ kind: "idle" });
      setResolvedSlug(null);
    }
  }

  // Slug resolution — whenever the input settles on a plausible slug that is
  // not the company already on screen, look it up. Slugs that came straight
  // from the route (deep links, hash edits) resolve immediately; typed input
  // is debounced so the visitor sees live validation.
  const shownSlug = state.kind === "found" ? state.slug : null;
  useEffect(() => {
    const clean = input.trim().toLowerCase();
    if (clean.length < 3 || clean === shownSlug) return;
    const delay = clean === slugFromRoute ? 0 : 600;
    const timer = window.setTimeout(() => {
      void lookup(clean);
    }, delay);
    return () => window.clearTimeout(timer);
  }, [input, shownSlug, slugFromRoute, lookup]);

  const onInputChange = (value: string) => {
    setInput(value);
    if (value.trim().length < 3) setState({ kind: "idle" });
  };

  const switchCompany = () => {
    setResolvedSlug(null);
    setState({ kind: "idle" });
    setInput("");
    navigate("/careers", { replace: true });
  };

  const company = state.kind === "found" ? state.company : null;
  const slug = state.kind === "found" ? state.slug : null;

  // Keep filters/sort/page in the URL (replace, no history spam) so a
  // filtered view can be shared; search stays local per the URL-state rule.
  const onFiltersChange = useCallback(
    (queryString: string) => {
      if (!slug) return;
      navigate(`/careers/${slug}${queryString ? `?${queryString}` : ""}`, { replace: true });
    },
    [slug],
  );

  return (
    <div className="flex min-h-screen flex-col bg-muted/30">
      <header className="mx-auto flex h-16 w-full max-w-5xl items-center px-4 sm:px-6">
        <button
          type="button"
          onClick={() => navigate("/")}
          className="inline-flex items-center gap-2 rounded-md text-sm font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to home
        </button>
      </header>
      <main className="flex-1 px-4 pb-16 sm:px-6">
        <div className="mx-auto w-full max-w-5xl">
          <CareersHero company={company} state={state} />
          <CareersCompanyLookup
            state={state}
            input={input}
            onInputChange={onInputChange}
            lookup={lookup}
            switchCompany={switchCompany}
          />
          <CareersOpenRoles
            key={state.kind === "found" ? state.slug : state.kind}
            state={state}
            onApplyJob={setApplyJob}
            initialQuery={route.query}
            onFiltersChange={onFiltersChange}
          />
        </div>
      </main>

      <footer className="py-6 text-center">
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} WorkZen HR</p>
      </footer>

      <ApplyDialog job={applyJob} company={company} slug={slug} onClose={() => setApplyJob(null)} />
    </div>
  );
}
