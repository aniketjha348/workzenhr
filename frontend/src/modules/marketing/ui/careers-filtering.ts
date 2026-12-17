// Careers page — client-side role search, facet filtering and sorting.
//
// Pure helpers kept out of the components so the filtering rules are unit
// tested: multi-select facets (empty selection = no constraint), free-text
// search across title/description/department/location/type/work mode, and
// newest/oldest sort by postedAt (undated roles last in newest order).

import { statusLabel } from "@/shared/utils/format";
import type { CareersJob } from "./careers-types";

export type CareersSort = "newest" | "oldest";

export interface CareersJobFilters {
  query: string;
  departments: string[];
  locations: string[];
  workModes: string[];
  employmentTypes: string[];
  sort: CareersSort;
}

/** Roles shown per page in the open-roles list. */
export const ROLES_PAGE_SIZE = 5;

export const EMPTY_CAREERS_FILTERS: CareersJobFilters = {
  query: "",
  departments: [],
  locations: [],
  workModes: [],
  employmentTypes: [],
  sort: "newest",
};

export interface CareersJobFacets {
  departments: string[];
  locations: string[];
  workModes: string[];
  employmentTypes: string[];
}

function uniqueSorted(values: Array<string | null | undefined>): string[] {
  return [
    ...new Set(
      values.filter((value): value is string => typeof value === "string" && value.trim().length > 0),
    ),
  ].sort((a, b) => a.localeCompare(b));
}

export function careersJobFacets(jobs: readonly CareersJob[]): CareersJobFacets {
  return {
    departments: uniqueSorted(jobs.map((job) => job.department)),
    locations: uniqueSorted(jobs.map((job) => job.location)),
    workModes: uniqueSorted(jobs.map((job) => job.workMode)),
    employmentTypes: uniqueSorted(jobs.map((job) => job.employmentType)),
  };
}

function matchesQuery(job: CareersJob, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  const haystack = [
    job.title,
    job.description ?? "",
    job.department ?? "",
    job.location ?? "",
    job.employmentType,
    statusLabel(job.employmentType),
    job.workMode,
    statusLabel(job.workMode),
  ]
    .join(" ")
    .toLowerCase();
  return haystack.includes(q);
}

function matchesFacets(job: CareersJob, filters: CareersJobFilters): boolean {
  if (filters.departments.length > 0 && !filters.departments.includes(job.department ?? "")) return false;
  if (filters.locations.length > 0 && !filters.locations.includes(job.location ?? "")) return false;
  if (filters.workModes.length > 0 && !filters.workModes.includes(job.workMode)) return false;
  if (filters.employmentTypes.length > 0 && !filters.employmentTypes.includes(job.employmentType)) {
    return false;
  }
  return true;
}

function postedTime(job: CareersJob): number {
  const parsed = Date.parse(job.postedAt);
  return Number.isFinite(parsed) ? parsed : 0;
}

export function applyCareersFilters(
  jobs: readonly CareersJob[],
  filters: CareersJobFilters,
): CareersJob[] {
  const filtered = jobs.filter((job) => matchesFacets(job, filters) && matchesQuery(job, filters.query));
  filtered.sort((a, b) => {
    const diff = postedTime(a) - postedTime(b);
    if (diff !== 0) return filters.sort === "oldest" ? diff : -diff;
    return a.title.localeCompare(b.title);
  });
  return filtered;
}

/**
 * Windowed page numbers with ellipsis gaps: always first + last, plus
 * `siblings` pages on each side of the current page.
 * e.g. current 5 of 10 → [1, "gap", 4, 5, 6, "gap", 10].
 */
export function paginationWindow(
  current: number,
  total: number,
  siblings = 1,
): Array<number | "gap"> {
  if (total <= 0) return [];
  if (total === 1) return [1];
  const pages = new Set<number>([1, total]);
  for (let p = current - siblings; p <= current + siblings; p += 1) {
    if (p >= 1 && p <= total) pages.add(p);
  }
  const sorted = [...pages].sort((a, b) => a - b);
  const items: Array<number | "gap"> = [];
  let previous = 0;
  for (const page of sorted) {
    if (page - previous > 1) items.push("gap");
    items.push(page);
    previous = page;
  }
  return items;
}
