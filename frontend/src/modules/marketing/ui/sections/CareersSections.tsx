"use client";

// Careers page sections (hero, company lookup, open roles) — moved verbatim
// from CareersPage.tsx (behaviour-preserving UI refactor).
import { useEffect, useMemo, useRef, useState, type Dispatch, type SetStateAction } from "react";
import {
  Briefcase,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Loader2,
  MapPin,
  Search,
  SlidersHorizontal,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { fmtDate, statusLabel } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import {
  applyCareersFilters,
  buildCareerFilterQuery,
  careersJobFacets,
  paginationWindow,
  parseCareerFiltersFromQuery,
  ROLES_PAGE_SIZE,
  type CareersSort,
} from "../careers-filtering";
import type { CareersJob, LookupState } from "../careers-types";

export function CareersHero({ company, state }: { company: string | null; state: LookupState }) {
  return (
    <section className="relative overflow-hidden pb-2 pt-6 sm:pt-10">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 -z-10">
        <div className="absolute left-1/2 top-[-220px] h-[440px] w-[840px] max-w-full -translate-x-1/2 rounded-full bg-emerald-200/30 blur-[110px] dark:bg-emerald-900/20" />
      </div>
      <div className="mx-auto max-w-2xl text-center">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700 dark:text-emerald-400">
          Careers
        </p>
        <h1 className="mt-3 text-balance text-3xl font-semibold tracking-tight sm:text-4xl">
          {company ? `Careers at ${company}` : "Find your company"}
        </h1>
        <p className="mx-auto mt-4 max-w-xl text-pretty text-sm leading-relaxed text-muted-foreground sm:text-base">
          {company && state.kind === "found"
            ? state.jobs.length > 0
              ? `${state.jobs.length} open ${state.jobs.length === 1 ? "role" : "roles"} — apply online, no account needed.`
              : "New openings will appear here as soon as they are posted."
            : "Browse open roles at companies running on WorkZen HR. Start with the company's careers address."}
        </p>
      </div>
    </section>
  );
}

export function CareersCompanyLookup({
  state,
  input,
  onInputChange,
  lookup,
  switchCompany,
}: {
  state: LookupState;
  input: string;
  onInputChange: (value: string) => void;
  lookup: (slug: string) => void;
  switchCompany: () => void;
}) {
  return (
    <>
      {/* Company lookup */}
      {state.kind === "found" ? (
      <div className="mt-6 text-center">
        <button
          type="button"
          onClick={switchCompany}
          className="rounded-md text-sm text-muted-foreground underline-offset-4 outline-none transition-colors hover:text-foreground hover:underline focus-visible:ring-2 focus-visible:ring-ring"
        >
          Looking for a different company?
        </button>
      </div>
    ) : (
      <Card className="mx-auto mt-8 w-full max-w-xl shadow-lg shadow-emerald-950/5 dark:shadow-black/40">
        <CardContent className="p-5 sm:p-6">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              void lookup(input);
            }}
            className="space-y-3"
            noValidate
          >
            <div className="space-y-2">
              <Label htmlFor="careers-slug">Company address</Label>
              <div className="flex flex-col gap-2 sm:flex-row">
                <Input
                  id="careers-slug"
                  placeholder="e.g. acme"
                  value={input}
                  onChange={(e) => onInputChange(e.target.value)}
                  autoComplete="off"
                  autoCapitalize="none"
                  autoCorrect="off"
                  spellCheck={false}
                  aria-invalid={state.kind === "notfound"}
                  aria-describedby="careers-slug-status"
                  className="flex-1"
                />
                <Button
                  type="submit"
                  disabled={state.kind === "searching" || input.trim().length < 3}
                >
                  {state.kind === "searching" ? (
                    <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                  ) : (
                    <Search className="h-4 w-4" aria-hidden="true" />
                  )}
                  View openings
                </Button>
              </div>
            </div>
          </form>
          <div id="careers-slug-status" aria-live="polite" className="mt-2">
            {state.kind === "idle" && (
              <p className="text-xs leading-relaxed text-muted-foreground">
                Enter the address from the company&apos;s careers link — for example{" "}
                <span className="font-medium text-foreground">acme</span>.
              </p>
            )}
            {state.kind === "searching" && (
              <p className="flex items-center gap-2 text-xs text-muted-foreground">
                <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                Looking up company…
              </p>
            )}
            {state.kind === "notfound" && (
              <p role="alert" className="text-xs font-medium leading-relaxed text-destructive">
                No openings found for this company. Double-check the address and try again.
              </p>
            )}
          </div>
        </CardContent>
      </Card>
      )}
    </>
  );
}

const EMPTY_JOBS: CareersJob[] = [];

function toggleInSet(setter: Dispatch<SetStateAction<Set<string>>>, value: string) {
  setter((prev) => {
    const next = new Set(prev);
    if (next.has(value)) next.delete(value);
    else next.add(value);
    return next;
  });
}

function FacetGroup({
  legend,
  options,
  selected,
  onToggle,
  labelFor,
}: {
  legend: string;
  options: string[];
  selected: Set<string>;
  onToggle: (value: string) => void;
  labelFor?: (value: string) => string;
}) {
  if (options.length === 0) return null;
  return (
    <fieldset>
      <legend className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
        {legend}
      </legend>
      <div className="mt-2 space-y-1.5">
        {options.map((option) => (
          <label key={option} className="flex cursor-pointer items-center gap-2 text-sm">
            <input
              type="checkbox"
              className="h-4 w-4 accent-primary focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
              checked={selected.has(option)}
              onChange={() => onToggle(option)}
            />
            <span className="truncate">{labelFor ? labelFor(option) : option}</span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}

export function CareersOpenRoles({
  state,
  onApplyJob,
  initialQuery,
  onFiltersChange,
}: {
  state: LookupState;
  onApplyJob: (job: CareersJob) => void;
  /** Deep-link query (e.g. dept=Engineering&page=2) hydrated once on mount. */
  initialQuery?: Record<string, string>;
  /** Called with the serialized filters/sort/page query string after mount and changes. */
  onFiltersChange?: (queryString: string) => void;
}) {
  const jobs = state.kind === "found" ? state.jobs : EMPTY_JOBS;
  const [initial] = useState(() => parseCareerFiltersFromQuery(initialQuery ?? {}));
  const [query, setQuery] = useState("");
  const [departments, setDepartments] = useState<Set<string>>(() => new Set(initial.departments));
  const [locations, setLocations] = useState<Set<string>>(() => new Set(initial.locations));
  const [workModes, setWorkModes] = useState<Set<string>>(() => new Set(initial.workModes));
  const [employmentTypes, setEmploymentTypes] = useState<Set<string>>(
    () => new Set(initial.employmentTypes),
  );
  const [sort, setSort] = useState<CareersSort>(initial.sort);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [page, setPage] = useState(initial.page);

  const facets = useMemo(() => careersJobFacets(jobs), [jobs]);
  const filteredJobs = useMemo(
    () =>
      applyCareersFilters(jobs, {
        query,
        departments: [...departments],
        locations: [...locations],
        workModes: [...workModes],
        employmentTypes: [...employmentTypes],
        sort,
      }),
    [jobs, query, departments, locations, workModes, employmentTypes, sort],
  );

  const activeFacetCount =
    departments.size + locations.size + workModes.size + employmentTypes.size;
  const hasActive = query.trim().length > 0 || activeFacetCount > 0;

  // Any change to search/facets/sort returns to page 1 (render-phase reset).
  const filterKey = [
    query.trim().toLowerCase(),
    [...departments].sort().join(","),
    [...locations].sort().join(","),
    [...workModes].sort().join(","),
    [...employmentTypes].sort().join(","),
    sort,
  ].join("|");
  const [lastFilterKey, setLastFilterKey] = useState(filterKey);
  if (filterKey !== lastFilterKey) {
    setLastFilterKey(filterKey);
    setPage(1);
  }

  const totalPages = Math.max(1, Math.ceil(filteredJobs.length / ROLES_PAGE_SIZE));
  const currentPage = Math.min(page, totalPages);
  const pageStart = (currentPage - 1) * ROLES_PAGE_SIZE;
  const pagedJobs = filteredJobs.slice(pageStart, pageStart + ROLES_PAGE_SIZE);

  // Persist filters/sort/page (not free-text search) so a filtered view can be
  // shared. The ref keeps the effect keyed on the serialized string only.
  const filtersSerialized = buildCareerFilterQuery({
    departments: [...departments],
    locations: [...locations],
    workModes: [...workModes],
    employmentTypes: [...employmentTypes],
    sort,
    page: currentPage,
  });
  const onFiltersChangeRef = useRef(onFiltersChange);
  useEffect(() => {
    onFiltersChangeRef.current = onFiltersChange;
  });
  useEffect(() => {
    onFiltersChangeRef.current?.(filtersSerialized);
  }, [filtersSerialized]);

  function clearAll() {
    setQuery("");
    setDepartments(new Set());
    setLocations(new Set());
    setWorkModes(new Set());
    setEmploymentTypes(new Set());
    setSort("newest");
    setPage(1);
  }

  return (
    <>
      {/* Open roles */}
      <section aria-labelledby="open-roles-heading" className="mt-10 sm:mt-14">
      {state.kind === "searching" && (
        <div className="space-y-4" aria-label="Loading open roles">
          {[0, 1].map((i) => (
            <div key={i} className="rounded-xl border bg-card p-6 shadow-sm">
              <Skeleton className="h-5 w-1/3" />
              <Skeleton className="mt-3 h-4 w-1/2" />
              <Skeleton className="mt-5 h-4 w-full" />
            </div>
          ))}
        </div>
      )}

      {state.kind === "found" && state.jobs.length === 0 && (
        <Card>
          <CardContent className="flex flex-col items-center gap-3 px-6 py-12 text-center">
            <span className="flex h-11 w-11 items-center justify-center rounded-full bg-muted">
              <Briefcase className="h-5 w-5 text-muted-foreground" />
            </span>
            <h2 id="open-roles-heading" className="text-base font-semibold tracking-tight">
              No open positions right now
            </h2>
            <p className="max-w-sm text-sm leading-relaxed text-muted-foreground">
              {state.company} doesn&apos;t have any open roles at the moment. Check back soon
              — new openings appear here as soon as they are posted.
            </p>
          </CardContent>
        </Card>
      )}

      {state.kind === "found" && state.jobs.length > 0 && (
        <>
          <div className="flex items-baseline justify-between gap-3">
            <h2 id="open-roles-heading" className="text-lg font-semibold tracking-tight">
              Open roles
            </h2>
            <p className="text-sm text-muted-foreground">
              {hasActive
                ? `${filteredJobs.length} of ${state.jobs.length} ${state.jobs.length === 1 ? "role" : "roles"}`
                : `${state.jobs.length} ${state.jobs.length === 1 ? "role" : "roles"}`}
            </p>
          </div>

          {(state.jobs.length > 1 || hasActive) && (
            <div className="mt-5 space-y-3">
              <div className="flex flex-wrap items-center gap-2">
                <div className="relative min-w-0 flex-1">
                  <Search
                    className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground"
                    aria-hidden="true"
                  />
                  <Input
                    type="search"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    placeholder="Search roles by title, team or location…"
                    aria-label="Search open roles"
                    className="h-9 bg-card pl-8"
                  />
                </div>
                <Select value={sort} onValueChange={(value) => setSort(value as CareersSort)}>
                  <SelectTrigger aria-label="Sort roles" className="h-9 w-[150px] bg-card">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="newest">Newest first</SelectItem>
                    <SelectItem value="oldest">Oldest first</SelectItem>
                  </SelectContent>
                </Select>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="h-9 md:hidden"
                  aria-expanded={filtersOpen}
                  aria-controls="careers-filters"
                  onClick={() => setFiltersOpen((open) => !open)}
                >
                  <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
                  Filters{activeFacetCount > 0 ? ` (${activeFacetCount})` : ""}
                </Button>
                {hasActive && (
                  <Button type="button" variant="ghost" size="sm" className="h-9" onClick={clearAll}>
                    Clear all
                  </Button>
                )}
              </div>

              <div
                id="careers-filters"
                className={cn(
                  "rounded-xl border bg-card p-4",
                  filtersOpen ? "block" : "hidden md:block",
                )}
              >
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                  <FacetGroup
                    legend="Department"
                    options={facets.departments}
                    selected={departments}
                    onToggle={(value) => toggleInSet(setDepartments, value)}
                  />
                  <FacetGroup
                    legend="Location"
                    options={facets.locations}
                    selected={locations}
                    onToggle={(value) => toggleInSet(setLocations, value)}
                  />
                  <FacetGroup
                    legend="Work mode"
                    options={facets.workModes}
                    selected={workModes}
                    onToggle={(value) => toggleInSet(setWorkModes, value)}
                    labelFor={statusLabel}
                  />
                  <FacetGroup
                    legend="Employment type"
                    options={facets.employmentTypes}
                    selected={employmentTypes}
                    onToggle={(value) => toggleInSet(setEmploymentTypes, value)}
                    labelFor={statusLabel}
                  />
                </div>
              </div>
            </div>
          )}

          {filteredJobs.length === 0 ? (
            <Card className="mt-5">
              <CardContent className="flex flex-col items-center gap-3 px-6 py-10 text-center">
                <span className="flex h-11 w-11 items-center justify-center rounded-full bg-muted">
                  <Search className="h-5 w-5 text-muted-foreground" aria-hidden="true" />
                </span>
                <h3 className="text-base font-semibold tracking-tight">No roles match your search</h3>
                <p className="max-w-sm text-sm leading-relaxed text-muted-foreground">
                  Try a different keyword, or clear the filters to see all {state.jobs.length} open{" "}
                  {state.jobs.length === 1 ? "role" : "roles"}.
                </p>
                <Button type="button" variant="outline" size="sm" onClick={clearAll}>
                  Clear all filters
                </Button>
              </CardContent>
            </Card>
          ) : (
            <>
              <div className="mt-5 space-y-4">
                {pagedJobs.map((job) => (
                  <JobCard key={job.id} job={job} onApply={() => onApplyJob(job)} />
                ))}
              </div>
              {totalPages > 1 && (
                <nav
                  aria-label="Roles pagination"
                  className="mt-6 flex flex-wrap items-center justify-between gap-3"
                >
                  <p className="text-sm text-muted-foreground">
                    Showing {pageStart + 1}–{Math.min(pageStart + ROLES_PAGE_SIZE, filteredJobs.length)} of{" "}
                    {filteredJobs.length}
                  </p>
                  <div className="flex flex-wrap items-center gap-1">
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      className="px-2"
                      aria-label="Previous page"
                      disabled={currentPage === 1}
                      onClick={() => setPage(currentPage - 1)}
                    >
                      <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                    </Button>
                    {paginationWindow(currentPage, totalPages).map((item, index) =>
                      item === "gap" ? (
                        <span
                          key={`gap-${index}`}
                          aria-hidden="true"
                          className="px-1 text-sm text-muted-foreground"
                        >
                          …
                        </span>
                      ) : (
                        <Button
                          key={item}
                          type="button"
                          size="sm"
                          variant={item === currentPage ? "default" : "outline"}
                          className="min-w-8 justify-center px-2 tabular-nums"
                          aria-label={`Go to page ${item}`}
                          aria-current={item === currentPage ? "page" : undefined}
                          onClick={() => setPage(item)}
                        >
                          {item}
                        </Button>
                      ),
                    )}
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      className="px-2"
                      aria-label="Next page"
                      disabled={currentPage === totalPages}
                      onClick={() => setPage(currentPage + 1)}
                    >
                      <ChevronRight className="h-4 w-4" aria-hidden="true" />
                    </Button>
                  </div>
                </nav>
              )}
            </>
          )}
        </>
      )}
      </section>
    </>
  );
}

// ---- Role card -----------------------------------------------------------

function JobCard({ job, onApply }: { job: CareersJob; onApply: () => void }) {
  return (
    <article className="rounded-xl border bg-card p-5 shadow-sm sm:p-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0">
          <h3 className="text-base font-semibold tracking-tight sm:text-lg">{job.title}</h3>
          <div className="mt-2.5 flex flex-wrap items-center gap-x-3 gap-y-2 text-sm text-muted-foreground">
            {job.department && (
              <span className="inline-flex items-center rounded-full border border-emerald-200 bg-emerald-50 px-2.5 py-0.5 text-xs font-medium text-emerald-800 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300">
                {job.department}
              </span>
            )}
            <span className="inline-flex items-center rounded-full border bg-muted/60 px-2.5 py-0.5 text-xs font-medium">
              {statusLabel(job.workMode)}
            </span>
            {job.location && (
              <span className="inline-flex items-center gap-1.5">
                <MapPin className="h-3.5 w-3.5" />
                {job.location}
              </span>
            )}
            <span aria-hidden="true">·</span>
            <span>{statusLabel(job.employmentType)}</span>
          </div>
        </div>
        <Button onClick={onApply} className="w-full sm:w-auto sm:shrink-0">
          Apply
        </Button>
      </div>
      {job.description && (
        <p className="mt-4 line-clamp-4 text-sm leading-relaxed text-muted-foreground">
          {job.description}
        </p>
      )}
      <p className="mt-4 flex items-center gap-1.5 text-xs text-muted-foreground">
        <CalendarDays className="h-3.5 w-3.5" />
        Posted {fmtDate(job.postedAt)}
      </p>
    </article>
  );
}
