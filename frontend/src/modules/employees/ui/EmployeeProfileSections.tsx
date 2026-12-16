"use client";

// Employee detail — the five V15 profile sections (education, experience,
// skills, certifications, dependants/nominees) rendered below the personal
// and employment cards on the Profile tab. Each section loads its own list
// from /employees/{id}/{section} and opens the matching create/edit dialog;
// deletes go through the shared ConfirmDialog.
import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, statusLabel } from "@/shared/utils/format";
import { IconAction } from "./organization/organization-bits";
import {
  CertificationDialog, DependantDialog, EducationDialog, ExperienceDialog, SkillDialog,
} from "./EmployeeProfileSectionDialogs";
import {
  profileSectionKey,
  profileSectionUrl,
  unwrapList,
  type CertificationDTO,
  type DependantDTO,
  type EducationDTO,
  type ExperienceDTO,
  type ProfileSectionSegment,
  type SkillDTO,
} from "./employee-profile-types";

function useProfileSection<T>(employeeId: string, segment: ProfileSectionSegment) {
  return useQuery<T[]>({
    queryKey: profileSectionKey(employeeId, segment),
    queryFn: async () => unwrapList<T>(await api.get<unknown>(profileSectionUrl(employeeId, segment))),
  });
}

function fmtRange(start: string | null, end: string | null): string {
  if (!start && !end) return "—";
  if (!start) return `Until ${fmtDate(end)}`;
  return `${fmtDate(start)} – ${end ? fmtDate(end) : "Present"}`;
}

function SectionHeading({
  title, count, canWrite, addLabel, onAdd,
}: {
  title: string;
  count: number;
  canWrite: boolean;
  addLabel: string;
  onAdd: () => void;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <p className="text-sm font-semibold">
        {title}{" "}
        <span className="font-normal text-muted-foreground">({count})</span>
      </p>
      {canWrite && (
        <Button size="sm" variant="outline" onClick={onAdd}>
          <Plus className="mr-1.5 h-3.5 w-3.5" /> {addLabel}
        </Button>
      )}
    </div>
  );
}

type DeleteTarget = { id: string; label: string } | null;

function ProfileDeleteDialog({
  employeeId, segment, target, onClose,
}: {
  employeeId: string;
  segment: ProfileSectionSegment;
  target: DeleteTarget;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const mutation = useMutation({
    mutationFn: () => api.del(`${profileSectionUrl(employeeId, segment)}/${target!.id}`),
    onSuccess: () => {
      toast.success(`Deleted "${target!.label}"`);
      void qc.invalidateQueries({ queryKey: profileSectionKey(employeeId, segment) });
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });
  return (
    <ConfirmDialog
      open={Boolean(target)}
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={`Delete "${target?.label ?? ""}"?`}
      description="This removes the entry from the employee profile. You can not undo this action."
      confirmLabel="Delete"
      destructive
      onConfirm={async () => { await mutation.mutateAsync(); }}
    />
  );
}

function rowActions<T extends { id: string }>(
  canWrite: boolean,
  labelOf: (row: T) => string,
  onEdit: (row: T) => void,
  onDelete: (row: T) => void,
): Column<T>[] {
  if (!canWrite) return [];
  return [{
    key: "actions",
    header: "",
    className: "w-20",
    render: (row: T) => (
      <div className="flex justify-end gap-1">
        <IconAction label={`Edit ${labelOf(row)}`} onClick={() => onEdit(row)}><Pencil className="h-3.5 w-3.5" /></IconAction>
        <IconAction label={`Delete ${labelOf(row)}`} destructive onClick={() => onDelete(row)}><Trash2 className="h-3.5 w-3.5" /></IconAction>
      </div>
    ),
  }];
}

const byId = <T extends { id: string }>(row: T) => row.id;

function EducationSection({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  const query = useProfileSection<EducationDTO>(employeeId, "education");
  const [dialog, setDialog] = useState<{ open: boolean; initial: EducationDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget>(null);
  const columns = useMemo<Column<EducationDTO>[]>(() => [
    { key: "institution", header: "Institution", render: (d) => <span className="font-medium">{d.institution}</span> },
    { key: "degree", header: "Degree", render: (d) => d.degree },
    { key: "field", header: "Field of study", render: (d) => d.fieldOfStudy ?? "—" },
    { key: "period", header: "Period", render: (d) => fmtRange(d.startDate, d.endDate) },
    ...rowActions<EducationDTO>(canWrite, (d) => d.institution, (d) => setDialog({ open: true, initial: d }), (d) => setDeleteTarget({ id: d.id, label: d.institution })),
  ], [canWrite]);
  const rows = query.data ?? [];
  return (
    <section className="space-y-3">
      <SectionHeading title="Education" count={rows.length} canWrite={canWrite} addLabel="Add education" onAdd={() => setDialog({ open: true, initial: null })} />
      <DataTable columns={columns} rows={rows} rowKey={byId} loading={query.isLoading} error={query.isError} onRetry={() => void query.refetch()} emptyTitle="No education recorded" emptyDescription="Degrees and institutions appear here." />
      <EducationDialog employeeId={employeeId} open={dialog.open} onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))} initial={dialog.initial} />
      <ProfileDeleteDialog employeeId={employeeId} segment="education" target={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </section>
  );
}

function ExperienceSection({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  const query = useProfileSection<ExperienceDTO>(employeeId, "experience");
  const [dialog, setDialog] = useState<{ open: boolean; initial: ExperienceDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget>(null);
  const columns = useMemo<Column<ExperienceDTO>[]>(() => [
    { key: "employer", header: "Employer", render: (d) => <span className="font-medium">{d.employer}</span> },
    { key: "title", header: "Job title", render: (d) => d.jobTitle },
    { key: "period", header: "Period", render: (d) => fmtRange(d.startDate, d.endDate) },
    { key: "description", header: "Description", render: (d) => d.description ? <span className="line-clamp-2">{d.description}</span> : "—" },
    ...rowActions<ExperienceDTO>(canWrite, (d) => d.employer, (d) => setDialog({ open: true, initial: d }), (d) => setDeleteTarget({ id: d.id, label: d.employer })),
  ], [canWrite]);
  const rows = query.data ?? [];
  return (
    <section className="space-y-3">
      <SectionHeading title="Experience" count={rows.length} canWrite={canWrite} addLabel="Add experience" onAdd={() => setDialog({ open: true, initial: null })} />
      <DataTable columns={columns} rows={rows} rowKey={byId} loading={query.isLoading} error={query.isError} onRetry={() => void query.refetch()} emptyTitle="No experience recorded" emptyDescription="Previous employers and roles appear here." />
      <ExperienceDialog employeeId={employeeId} open={dialog.open} onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))} initial={dialog.initial} />
      <ProfileDeleteDialog employeeId={employeeId} segment="experience" target={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </section>
  );
}

function SkillsSection({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  const query = useProfileSection<SkillDTO>(employeeId, "skills");
  const [dialog, setDialog] = useState<{ open: boolean; initial: SkillDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget>(null);
  const columns = useMemo<Column<SkillDTO>[]>(() => [
    { key: "skill", header: "Skill", render: (d) => <span className="font-medium">{d.skillName}</span> },
    { key: "proficiency", header: "Proficiency", render: (d) => d.proficiency ? <Badge variant="outline" className="text-xs">{statusLabel(d.proficiency)}</Badge> : "—" },
    ...rowActions<SkillDTO>(canWrite, (d) => d.skillName, (d) => setDialog({ open: true, initial: d }), (d) => setDeleteTarget({ id: d.id, label: d.skillName })),
  ], [canWrite]);
  const rows = query.data ?? [];
  return (
    <section className="space-y-3">
      <SectionHeading title="Skills" count={rows.length} canWrite={canWrite} addLabel="Add skill" onAdd={() => setDialog({ open: true, initial: null })} />
      <DataTable columns={columns} rows={rows} rowKey={byId} loading={query.isLoading} error={query.isError} onRetry={() => void query.refetch()} emptyTitle="No skills recorded" emptyDescription="Skills and proficiency levels appear here." />
      <SkillDialog employeeId={employeeId} open={dialog.open} onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))} initial={dialog.initial} />
      <ProfileDeleteDialog employeeId={employeeId} segment="skills" target={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </section>
  );
}

function CertificationsSection({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  const query = useProfileSection<CertificationDTO>(employeeId, "certifications");
  const [dialog, setDialog] = useState<{ open: boolean; initial: CertificationDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget>(null);
  const columns = useMemo<Column<CertificationDTO>[]>(() => [
    { key: "name", header: "Certification", render: (d) => <span className="font-medium">{d.name}</span> },
    { key: "issuer", header: "Issuer", render: (d) => d.issuer ?? "—" },
    { key: "issued", header: "Issued", render: (d) => d.issuedDate ? fmtDate(d.issuedDate) : "—" },
    { key: "expiry", header: "Expires", render: (d) => d.expiryDate ? fmtDate(d.expiryDate) : "—" },
    ...rowActions<CertificationDTO>(canWrite, (d) => d.name, (d) => setDialog({ open: true, initial: d }), (d) => setDeleteTarget({ id: d.id, label: d.name })),
  ], [canWrite]);
  const rows = query.data ?? [];
  return (
    <section className="space-y-3">
      <SectionHeading title="Certifications" count={rows.length} canWrite={canWrite} addLabel="Add certification" onAdd={() => setDialog({ open: true, initial: null })} />
      <DataTable columns={columns} rows={rows} rowKey={byId} loading={query.isLoading} error={query.isError} onRetry={() => void query.refetch()} emptyTitle="No certifications recorded" emptyDescription="Professional certifications appear here." />
      <CertificationDialog employeeId={employeeId} open={dialog.open} onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))} initial={dialog.initial} />
      <ProfileDeleteDialog employeeId={employeeId} segment="certifications" target={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </section>
  );
}

function DependantsSection({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  const query = useProfileSection<DependantDTO>(employeeId, "dependants");
  const [dialog, setDialog] = useState<{ open: boolean; initial: DependantDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget>(null);
  const columns = useMemo<Column<DependantDTO>[]>(() => [
    { key: "name", header: "Name", render: (d) => <span className="font-medium">{d.name}</span> },
    { key: "relation", header: "Relation", render: (d) => d.relation ?? "—" },
    { key: "dob", header: "Date of birth", render: (d) => d.dateOfBirth ? fmtDate(d.dateOfBirth) : "—" },
    { key: "nominee", header: "Nominee", render: (d) => d.nominee ? <Badge variant="secondary" className="text-xs">Nominee</Badge> : "—" },
    { key: "share", header: "Share", className: "text-right", render: (d) => d.nomineePct != null ? `${d.nomineePct}%` : "—" },
    ...rowActions<DependantDTO>(canWrite, (d) => d.name, (d) => setDialog({ open: true, initial: d }), (d) => setDeleteTarget({ id: d.id, label: d.name })),
  ], [canWrite]);
  const rows = query.data ?? [];
  return (
    <section className="space-y-3">
      <SectionHeading title="Dependants & nominees" count={rows.length} canWrite={canWrite} addLabel="Add dependant" onAdd={() => setDialog({ open: true, initial: null })} />
      <DataTable columns={columns} rows={rows} rowKey={byId} loading={query.isLoading} error={query.isError} onRetry={() => void query.refetch()} emptyTitle="No dependants recorded" emptyDescription="Family members and benefit nominees appear here." />
      <DependantDialog employeeId={employeeId} open={dialog.open} onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))} initial={dialog.initial} />
      <ProfileDeleteDialog employeeId={employeeId} segment="dependants" target={deleteTarget} onClose={() => setDeleteTarget(null)} />
    </section>
  );
}

export function EmployeeProfileSections({ employeeId, canWrite }: { employeeId: string; canWrite: boolean }) {
  return (
    <div className="space-y-8">
      <EducationSection employeeId={employeeId} canWrite={canWrite} />
      <ExperienceSection employeeId={employeeId} canWrite={canWrite} />
      <SkillsSection employeeId={employeeId} canWrite={canWrite} />
      <CertificationsSection employeeId={employeeId} canWrite={canWrite} />
      <DependantsSection employeeId={employeeId} canWrite={canWrite} />
    </div>
  );
}
