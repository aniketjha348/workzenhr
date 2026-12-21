"use client";

// Employee detail — profile, documents and history tab sections.
// Split from EmployeeDetailPage.tsx (behavior-preserving).
import {
  ArrowRightLeft, Briefcase, Download, LogOut, TrendingUp, Upload, UserPlus, Wallet,
} from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { TabsContent } from "@/components/ui/tabs";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { EmptyState } from "@/components/shared/EmptyState";
import { CopyButton } from "@/components/shared/CopyButton";
import { RevealValue } from "@/components/shared/RevealValue";
import { downloadEmployeeDocument } from "@/modules/employees/services/employee-api";
import { fmtDate, fmtDateTime, statusLabel } from "@/shared/utils/format";
import { DefRow } from "./EmployeeDetailBits";
import { EmployeeProfileSections } from "./EmployeeProfileSections";
import { EmployeeCustomFieldsSection } from "./EmployeeCustomFieldsSection";
import { EmployeeFieldHistory } from "./EmployeeHistorySection";
import { ProfileCompletenessCard } from "./ProfileCompletenessCard";
import { ProfileChangeRequestsCard } from "./ProfileChangeRequestsCard";
import type { EmployeeDTO } from "@/modules/employees/types";
import type { DocumentDTO } from "@/modules/documents/types";
import type { EmployeeEventDTO } from "./employee-detail-types";

const EVENT_ICONS: Record<string, typeof UserPlus> = {
  HIRED: UserPlus,
  STATUS_CHANGE: ArrowRightLeft,
  PROMOTION: TrendingUp,
  SALARY_REVISION: Wallet,
  EXIT: LogOut,
};

const DOCUMENT_COLUMNS: Column<DocumentDTO>[] = [
  { key: "name", header: "Name", render: (d) => <span className="font-medium">{d.name}</span> },
  { key: "category", header: "Category", render: (d) => <Badge variant="outline" className="text-xs">{statusLabel(d.category)}</Badge> },
  { key: "visibility", header: "Visibility", render: (d) => <Badge variant="secondary" className="text-xs uppercase">{d.visibility}</Badge> },
  {
    key: "expires", header: "Expires",
    render: (d) => d.expiresAt ? fmtDate(d.expiresAt) : "—",
  },
  { key: "size", header: "Size", render: (d) => formatBytes(d.sizeBytes) },
  { key: "uploaded", header: "Uploaded", render: (d) => fmtDate(d.createdAt) },
  {
    key: "actions", header: "", className: "w-10",
    render: (d) => (
      <button
        type="button"
        title="Download"
        aria-label={`Download ${d.name}`}
        className="rounded-md p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground"
        onClick={async () => {
          try {
            await downloadEmployeeDocument(d.id, d.name);
          } catch (err) {
            toast.error((err as Error).message);
          }
        }}
      >
        <Download className="h-4 w-4" />
      </button>
    ),
  },
];

const documentRowKey = (d: DocumentDTO) => d.id;

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function ProfileTab({
  employee,
  canWrite,
  onEditPersonal,
}: {
  employee: EmployeeDTO;
  canWrite: boolean;
  onEditPersonal: () => void;
}) {
  return (
    <TabsContent value="profile" className="mt-4 space-y-8">
      <ProfileCompletenessCard employeeId={employee.id} onEditPersonal={onEditPersonal} />
      <div className="grid gap-4 md:grid-cols-2">
        <Card className="shadow-xs">
          <CardHeader className="pb-2"><CardTitle as="h3" className="text-sm font-medium">Personal</CardTitle></CardHeader>
          <CardContent className="pt-0">
            <dl>
              <DefRow label="Email">
                {employee.email ? (
                  <span className="inline-flex items-center justify-end gap-1">
                    <span className="break-all">{employee.email}</span>
                    <CopyButton text={employee.email} label="email" />
                  </span>
                ) : (
                  "—"
                )}
              </DefRow>
              <DefRow label="Phone">
                <RevealValue value={employee.phone} label="phone number" />
              </DefRow>
              <DefRow label="Date of birth">{employee.dateOfBirth ? fmtDate(employee.dateOfBirth) : "—"}</DefRow>
              <DefRow label="Gender">{employee.gender ? statusLabel(employee.gender) : "—"}</DefRow>
              {(employee.emergencyContactName || employee.emergencyContactPhone) && (
                <>
                  <DefRow label="Emergency contact">{employee.emergencyContactName ?? "—"}</DefRow>
                  <DefRow label="Emergency phone">
                    <RevealValue value={employee.emergencyContactPhone} label="emergency contact phone" />
                  </DefRow>
                </>
              )}
            </dl>
          </CardContent>
        </Card>
        <Card className="shadow-xs">
          <CardHeader className="pb-2"><CardTitle as="h3" className="text-sm font-medium">Employment</CardTitle></CardHeader>
          <CardContent className="pt-0">
            <dl>
              <DefRow label="Employment type">{statusLabel(employee.employmentType)}</DefRow>
              <DefRow label="Status"><StatusBadge value={employee.employmentStatus} /></DefRow>
              <DefRow label="Joining date">{fmtDate(employee.joiningDate)}</DefRow>
              <DefRow label="Exit date">{employee.exitDate ? fmtDate(employee.exitDate) : "—"}</DefRow>
              <DefRow label="Work location">{employee.workLocation ?? "—"}</DefRow>
              <DefRow label="Record created">{fmtDate(employee.createdAt)}</DefRow>
            </dl>
          </CardContent>
        </Card>
      </div>
      <EmployeeProfileSections employeeId={employee.id} canWrite={canWrite} />
      <ProfileChangeRequestsCard employeeId={employee.id} canWrite={canWrite} />
      <EmployeeCustomFieldsSection employeeId={employee.id} canWrite={canWrite} />
    </TabsContent>
  );
}

export function DocumentsTab({ documents, canUploadDocs, onUploadDocument }: {
  documents: DocumentDTO[];
  canUploadDocs: boolean;
  onUploadDocument: () => void;
}) {
  return (
    <TabsContent value="documents" className="mt-4 space-y-4">
      {canUploadDocs && (
        <div className="flex justify-end">
          <Button onClick={() => onUploadDocument()}>
            <Upload className="mr-1.5 h-4 w-4" /> Upload document
          </Button>
        </div>
      )}
      <DataTable
        columns={DOCUMENT_COLUMNS}
        rows={documents}
        rowKey={documentRowKey}
        emptyTitle="No documents"
        emptyDescription="Files uploaded for this employee appear here."
      />
    </TabsContent>
  );
}

export function HistoryTab({ events, employeeId }: { events: EmployeeEventDTO[]; employeeId: string }) {
  return (
    <TabsContent value="history" className="mt-4 space-y-4">
      <Card className="shadow-xs">
        <CardHeader className="pb-2"><CardTitle as="h3" className="text-sm font-medium">Timeline</CardTitle></CardHeader>
        <CardContent className="pt-0">
          {events.length === 0 ? (
            <EmptyState title="No events recorded yet." className="py-6" />
          ) : (
            <ol>
              {events.map((e, i) => {
                const Icon = EVENT_ICONS[e.type] ?? Briefcase;
                return (
                  <li key={e.id} className="relative pb-6 pl-11 last:pb-0">
                    {i !== events.length - 1 && <span className="absolute bottom-0 left-[15px] top-9 w-px bg-border" />}
                    <span aria-hidden="true" className="absolute left-0 top-0 flex h-8 w-8 items-center justify-center rounded-full border bg-card">
                      <Icon className="h-3.5 w-3.5 text-primary-strong" />
                    </span>
                    <div>
                      <p className="text-sm font-medium">{statusLabel(e.type)}</p>
                      <p className="mt-0.5 text-sm text-muted-foreground">{e.detail}</p>
                      <p className="mt-1 text-xs text-muted-foreground/80">{e.actorEmail} · {fmtDateTime(e.createdAt)}</p>
                    </div>
                  </li>
                );
              })}
            </ol>
          )}
        </CardContent>
      </Card>
      <EmployeeFieldHistory employeeId={employeeId} />
    </TabsContent>
  );
}
