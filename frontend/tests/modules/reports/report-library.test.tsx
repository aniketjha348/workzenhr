import { describe, expect, test } from "bun:test";
import { render } from "@testing-library/react";
import { ReportLibrary } from "@/modules/reports/ui/ReportLibrary";
import type { ReportCatalog } from "@/modules/reports/services/reports-api";

const catalog: ReportCatalog = {
  categories: [
    {
      key: "workforce",
      label: "Workforce",
      reports: [
        {
          key: "headcount",
          label: "Headcount",
          description: "Headcount trend.",
          category: "workforce",
          permission: "reports:read",
          custom: false,
          exportable: true,
          parameters: ["population"],
        },
      ],
    },
    {
      key: "payroll",
      label: "Payroll",
      reports: [
        {
          key: "payroll",
          label: "Payroll",
          description: "Run totals.",
          category: "payroll",
          permission: "payroll:read_all",
          custom: false,
          exportable: true,
          parameters: ["year"],
        },
      ],
    },
  ],
  note: "Only real packs.",
};

describe("ReportLibrary", () => {
  test("renders real reports and hides ones the user cannot open", () => {
    const { container } = render(
      <ReportLibrary
        catalog={catalog}
        hiddenKeys={["payroll"]}
        onOpenReport={() => undefined}
        onOpenBuilder={() => undefined}
      />,
    );
    const text = container.textContent ?? "";
    expect(text).toContain("Headcount");
    expect(text).not.toContain("Payroll");
    expect(text).toContain("Build your own report");
    expect(text).toContain("People filters");
    expect(text).toContain("Only real packs.");
  });
});
