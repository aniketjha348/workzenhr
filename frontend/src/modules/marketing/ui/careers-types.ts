// Careers page API shapes — split from CareersPage.tsx (behaviour-preserving
// UI refactor); shared by the page, its sections and the apply dialog.
export interface CareersJob {
  id: string;
  title: string;
  department: string | null;
  location: string | null;
  employmentType: string;
  workMode: string;
  description: string | null;
  postedAt: string;
}

export type LookupState =
  | { kind: "idle" }
  | { kind: "searching" }
  | { kind: "found"; company: string; slug: string; jobs: CareersJob[] }
  | { kind: "notfound" };
