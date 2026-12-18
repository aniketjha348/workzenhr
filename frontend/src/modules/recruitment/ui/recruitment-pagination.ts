import type { ListResponse } from "@/shared/types/common.types";

// UX-01: paging maths for the recruitment boards. The backend list endpoints
// are paged (rows/total/page/pageSize), so the UI accumulates pages instead of
// asking for one giant first page that silently drops older records.

/** Rows per request for the recruitment boards (the backend caps at 100). */
export const RECRUITMENT_PAGE_SIZE = 50;

/**
 * TanStack infinite-query `getNextPageParam`: fetch the next page while the
 * rows loaded so far are fewer than the authorized total, else stop.
 */
export function nextRecruitmentPage(last: ListResponse<unknown> | undefined): number | undefined {
  if (!last) return undefined;
  const page = last.page ?? 1;
  const pageSize = last.pageSize ?? 0;
  const total = last.total ?? 0;
  return pageSize > 0 && page * pageSize < total ? page + 1 : undefined;
}

/** All loaded rows in page order (the tabs render this flat list). */
export function flattenRecruitmentPages<T>(pages: ListResponse<T>[] | undefined): T[] {
  if (!pages) return [];
  return pages.flatMap((p) => p.rows ?? []);
}

/** Authorized total from the first page; 0 until something is loaded. */
export function recruitmentTotal(pages: ListResponse<unknown>[] | undefined): number {
  return pages?.[0]?.total ?? 0;
}
