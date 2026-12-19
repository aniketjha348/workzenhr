import type { ListResponse } from "@/shared/types/common.types";

// PERF-03: paging maths for the performance goals board. The backend goals
// list endpoint is paged (rows/total/page/pageSize), so the UI accumulates
// pages instead of asking for one fixed first page that silently drops older
// goals.

/** Rows per request for the goals board (the backend caps at 100). */
export const PERFORMANCE_GOALS_PAGE_SIZE = 50;

/**
 * TanStack infinite-query `getNextPageParam`: fetch the next page while the
 * rows loaded so far are fewer than the authorized total, else stop.
 */
export function nextPerformanceGoalsPage(last: ListResponse<unknown> | undefined): number | undefined {
  if (!last) return undefined;
  const page = last.page ?? 1;
  const pageSize = last.pageSize ?? 0;
  const total = last.total ?? 0;
  return pageSize > 0 && page * pageSize < total ? page + 1 : undefined;
}

/** All loaded rows in page order. */
export function flattenPerformanceGoalPages<T>(pages: ListResponse<T>[] | undefined): T[] {
  if (!pages) return [];
  return pages.flatMap((p) => p.rows ?? []);
}
