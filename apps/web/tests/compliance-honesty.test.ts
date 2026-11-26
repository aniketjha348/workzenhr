import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, path), "utf8")

describe("COMPLIANCE-HONESTY-01 preview labeling", () => {
  const exportRoute = read("apps/web/src/app/api/v1/tenant/payroll/runs/[id]/export/route.ts")

  test("every statutory export carries the WORKZENHR PREVIEW banner", () => {
    expect(exportRoute).toContain("previewBanner")
    expect(exportRoute).toContain("NOT an official statutory filing")
    // all four export types are labelled
    expect(exportRoute).toContain('previewBanner("EPF ECR"')
    expect(exportRoute).toContain('previewBanner("ESI contribution worksheet"')
    expect(exportRoute).toContain('previewBanner("Bank transfer worksheet"')
    expect(exportRoute).toContain('previewBanner("TDS (Form 24Q) worksheet"')
  })

  test("preview filenames can never be mistaken for official upload files", () => {
    expect(exportRoute).toContain("-preview.txt")
    expect((exportRoute.match(/-preview\.csv/g) || []).length).toBe(3)
    expect(exportRoute).not.toMatch(/filename = `ECR-\$\{period\}-\$\{ctx\.tenant\.slug\}\.txt`/)
  })

  test("the run dialog labels the section as preview worksheets", () => {
    const dialog = read("apps/web/src/components/hrms/tenant-payroll/run-dialog.tsx")
    expect(dialog).toContain("Preview worksheets")
    expect(dialog).toContain("not official statutory filings")
    expect(dialog).toContain("verify against the official portal format")
  })

  test("COMPLIANCE.md documents the preview labeling", () => {
    const doc = read("doc/COMPLIANCE.md")
    expect(doc).toContain("preview worksheets")
    expect(doc).toContain("-preview")
    expect(doc).toContain("NOT an official statutory filing")
  })
})
