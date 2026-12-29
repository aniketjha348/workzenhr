"use client";

// WorkZen HR — Reports module hub (issue #114).
//
// One page, four surfaces: the categorized library (with the six fixed
// reports), the custom builder, saved reports and the admin export audit.
// Every fixed report shares one catalog-driven parameter bar and export
// contract, so a report can never show a filter its backend ignores.

import { useId, useMemo } from "react";
import { BarChart3 } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { format, subDays } from "date-fns";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { todayStr } from "@/shared/utils/format";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { api } from "@/shared/middleware/client-api.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { isDateParam } from "./report-parameters";
import {
  fetchReportCatalog,
  reportQueryString,
  withQuery,
  type ReportDefinition,
  type ReportParams,
} from "../services/reports-api";
import { ReportLibrary } from "./ReportLibrary";
import { ReportParameterBar } from "./ReportParameterBar";
import { ReportBuilder } from "./ReportBuilder";
import { SavedReports } from "./SavedReports";
import { ExportAuditPanel } from "./ExportAuditPanel";
import { AttritionReport } from "./AttritionReport";
import { AttendanceReport } from "./AttendanceReport";
import { HeadcountReport } from "./HeadcountReport";
import { LeaveReport } from "./LeaveReport";
import { PayrollReport } from "./PayrollReport";
import { RecruitmentReport } from "./RecruitmentReport";

type TopTab = "library" | "builder" | "saved" | "audit";

interface OrgOptions {
  departments: { id: string; name: string }[];
  locations: { id: string; name: string }[];
}

const CURRENT_YEAR = String(new Date().getFullYear());

function FixedReport({
  definition,
  queryString,
  params,
}: {
  definition: ReportDefinition;
  queryString: string;
  params: ReportParams;
}) {
  switch (definition.key) {
    case "headcount":
      return <HeadcountReport queryString={queryString} />;
    case "attendance":
      return <AttendanceReport queryString={queryString} enabled={params.from <= params.to} />;
    case "leave":
      return <LeaveReport queryString={queryString} year={params.year} />;
    case "payroll":
      return <PayrollReport queryString={queryString} year={params.year} />;
    case "attrition":
      return <AttritionReport queryString={queryString} />;
    case "recruitment":
      return <RecruitmentReport />;
    default:
      return <EmptyState title="Unknown report" description="This report is not available in this build." />;
  }
}

export default function ReportsPage() {
  const tabsId = useId();
  const session = useTenantSession();
  const permissions = usePermissions();
  // Payroll tab requires either payroll:read_all or employees:read_salary (server double-gate).
  const canViewPayroll = hasPerm(permissions, "payroll:read_all") || hasPerm(permissions, "employees:read_salary");
  const canAudit = hasPerm(permissions, "audit:read");

  // URL-backed surface state (defaults stripped). Invalid seeded values
  // narrow to the defaults WITHOUT write-back.
  const [tabParam, setTabParam] = useUrlString("tab", "library");
  const [reportParam, setReportParam] = useUrlString("report", "");
  const [yearParam, setYearParam] = useUrlString("year", CURRENT_YEAR);
  const defaultFrom = format(subDays(new Date(), 29), "yyyy-MM-dd");
  const defaultTo = todayStr();
  const [fromParam, setFromParam] = useUrlString("from", defaultFrom);
  const [toParam, setToParam] = useUrlString("to", defaultTo);
  const [departmentParam, setDepartmentParam] = useUrlString("department", "");
  const [locationParam, setLocationParam] = useUrlString("location", "");
  const [employmentTypeParam, setEmploymentTypeParam] = useUrlString("employmentType", "");
  const [savedId] = useUrlString("saved", "");

  const allowedYears = [CURRENT_YEAR, String(Number(CURRENT_YEAR) - 1), String(Number(CURRENT_YEAR) - 2)];
  const params: ReportParams = {
    from: isDateParam(fromParam) ? fromParam : defaultFrom,
    to: isDateParam(toParam) ? toParam : defaultTo,
    year: allowedYears.includes(yearParam) ? yearParam : CURRENT_YEAR,
    departmentId: departmentParam,
    locationId: locationParam,
    employmentType: employmentTypeParam,
  };

  const patchParams = (patch: Partial<ReportParams>) => {
    if (patch.from !== undefined) setFromParam(isDateParam(patch.from) ? patch.from : defaultFrom);
    if (patch.to !== undefined) setToParam(isDateParam(patch.to) ? patch.to : defaultTo);
    if (patch.year !== undefined) setYearParam(patch.year);
    if (patch.departmentId !== undefined) setDepartmentParam(patch.departmentId);
    if (patch.locationId !== undefined) setLocationParam(patch.locationId);
    if (patch.employmentType !== undefined) setEmploymentTypeParam(patch.employmentType);
  };

  const tabs = useMemo(
    () => [
      { key: "library", label: "Library" },
      { key: "builder", label: "Builder" },
      { key: "saved", label: "Saved" },
      ...(canAudit ? [{ key: "audit", label: "Export audit" }] : []),
    ],
    [canAudit],
  );
  const tab: TopTab = tabs.some((candidate) => candidate.key === tabParam)
    ? (tabParam as TopTab)
    : "library";

  const catalogQ = useQuery({ queryKey: ["report-catalog"], queryFn: fetchReportCatalog });
  const catalog = catalogQ.data;
  const openDefinition = useMemo(() => {
    if (!reportParam) return undefined;
    const definition = catalog?.categories
      .flatMap((category) => category.reports)
      .find((report) => report.key === reportParam);
    if (!definition) return undefined;
    if (definition.key === "payroll" && !canViewPayroll) return undefined;
    return definition;
  }, [catalog, reportParam, canViewPayroll]);

  const orgQ = useQuery({
    queryKey: ["reports-org-options"],
    queryFn: () => api.get<OrgOptions>("/api/v1/tenant/organization"),
    enabled: Boolean(openDefinition?.parameters.includes("population")),
  });

  if (!hasPerm(permissions, "reports:read")) {
    return (
      <>
        <PageHeader icon={BarChart3} animate title="Reports" description="Workforce analytics across every module." />
        <RestrictedState what="view reports" />
      </>
    );
  }
  if (session?.tenant.features?.reports === false || !(session?.planModules ?? []).includes("reports")) {
    return (
      <>
        <PageHeader icon={BarChart3} title="Reports" description="Workforce analytics across every module." />
        <RestrictedState what="use reports — it is not enabled on your plan" />
      </>
    );
  }

  const queryString = openDefinition
    ? reportQueryString(params, openDefinition.parameters)
    : "";
  const exportUrl = openDefinition
    ? withQuery(`/api/v1/tenant/reports/${openDefinition.key}?format=csv`, queryString)
    : "";

  return (
    <>
      <PageHeader
        icon={BarChart3}
        title="Reports"
        description="One library for workforce analytics: fixed packs, your own builder and saved reports."
      />
      <SegmentedTabs
        tabs={tabs}
        active={tab}
        onChange={(key) => {
          setTabParam(key);
          if (key !== "library") setReportParam("");
        }}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Reports sections"
      />

      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
      {tab === "library" && (
        catalogQ.error ? (
          <InlineErrorMessage
            message={catalogQ.error.message}
            error={catalogQ.error}
            onRetry={() => void catalogQ.refetch()}
          />
        ) : !catalog ? (
          <EmptyState title="Loading report library" description="Fetching the report packs available to you." />
        ) : openDefinition ? (
          <div className="space-y-4">
            <ReportParameterBar
              definition={openDefinition}
              params={params}
              onChange={patchParams}
              departments={orgQ.data?.departments ?? []}
              locations={orgQ.data?.locations ?? []}
              exportUrl={exportUrl}
              exportFilename={`${openDefinition.key}-report.csv`}
              onBack={() => setReportParam("")}
            />
            <FixedReport definition={openDefinition} queryString={queryString} params={params} />
          </div>
        ) : (
          <ReportLibrary
            catalog={catalog}
            hiddenKeys={canViewPayroll ? [] : ["payroll"]}
            onOpenReport={(key) => setReportParam(key)}
            onOpenBuilder={() => setTabParam("builder")}
          />
        )
      )}

      {tab === "builder" && (
        <ReportBuilder onSaved={() => setTabParam("saved")} />
      )}

      {tab === "saved" && <SavedReports focusId={savedId} />}

      {tab === "audit" && canAudit && <ExportAuditPanel />}
      </SegmentedTabPanel>
    </>
  );
}
