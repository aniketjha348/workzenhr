"use client";

// Organization — expandable nested department tree (V15). Data comes from
// GET /organization/departments/tree; the page falls back to a client-side
// build from the flat list when that endpoint is unavailable. Rows start
// expanded; the chevron toggles each subtree.
import { useState } from "react";
import { ChevronDown, ChevronRight, MapPin, Users } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/shared/EmptyState";
import { UserAvatar } from "@/components/shared/UserAvatar";
import type { DepartmentDTO, DepartmentTreeNodeDTO } from "@/modules/employees/types";
import { EntityActions } from "./organization-bits";

function toDepartmentDTO(node: DepartmentTreeNodeDTO, parentName: string | null): DepartmentDTO {
  return {
    id: node.id,
    name: node.name,
    description: node.description ?? null,
    headEmployeeId: node.headEmployeeId ?? null,
    headName: node.headName ?? null,
    location: node.location ?? null,
    employeeCount: node.employeeCount ?? undefined,
    parentId: node.parentId ?? null,
    parentName,
  };
}

function TreeRow({
  node, parentName, depth, canWrite, onEditDepartment, onDeleteDepartment,
}: {
  node: DepartmentTreeNodeDTO;
  parentName: string | null;
  depth: number;
  canWrite: boolean;
  onEditDepartment: (department: DepartmentDTO) => void;
  onDeleteDepartment: (department: DepartmentDTO) => void;
}) {
  const [expanded, setExpanded] = useState(true);
  const children = node.children ?? [];
  const hasChildren = children.length > 0;
  const dto = toDepartmentDTO(node, parentName);

  return (
    <li>
      <div
        className="flex items-center gap-2 px-3 py-2.5"
        style={{ paddingLeft: `${12 + depth * 24}px` }}
      >
        {hasChildren ? (
          <button
            type="button"
            onClick={() => setExpanded((v) => !v)}
            aria-expanded={expanded}
            aria-label={`${expanded ? "Collapse" : "Expand"} ${node.name}`}
            className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-muted-foreground hover:bg-muted hover:text-foreground"
          >
            {expanded ? <ChevronDown className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />}
          </button>
        ) : (
          <span className="w-6 shrink-0" aria-hidden="true" />
        )}
        <div className="flex min-w-0 flex-1 flex-wrap items-center gap-x-3 gap-y-1">
          <span className="truncate text-sm font-medium">{node.name}</span>
          {node.headName && (
            <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
              <UserAvatar name={node.headName} className="h-5 w-5 text-2xs" />
              {node.headName}
            </span>
          )}
          {node.location && (
            <span className="flex items-center gap-1 text-xs text-muted-foreground">
              <MapPin className="h-3 w-3" /> {node.location}
            </span>
          )}
          <Badge variant="outline" className="text-xs">
            <Users className="mr-1 h-3 w-3 text-primary-strong" />
            {node.employeeCount ?? 0}
          </Badge>
        </div>
        {canWrite && (
          <EntityActions
            name={node.name}
            onEdit={() => onEditDepartment(dto)}
            onDelete={() => onDeleteDepartment(dto)}
          />
        )}
      </div>
      {expanded && hasChildren && (
        <ul>
          {children.map((child) => (
            <TreeRow
              key={child.id}
              node={child}
              parentName={node.name}
              depth={depth + 1}
              canWrite={canWrite}
              onEditDepartment={onEditDepartment}
              onDeleteDepartment={onDeleteDepartment}
            />
          ))}
        </ul>
      )}
    </li>
  );
}

export function DepartmentTreeView({
  tree, canWrite, onEditDepartment, onDeleteDepartment,
}: {
  tree: DepartmentTreeNodeDTO[];
  canWrite: boolean;
  onEditDepartment: (department: DepartmentDTO) => void;
  onDeleteDepartment: (department: DepartmentDTO) => void;
}) {
  if (tree.length === 0) {
    return (
      <EmptyState
        title="No departments yet"
        description="Departments structure your org chart, reports and approvals."
      />
    );
  }
  return (
    <div className="overflow-hidden rounded-lg border bg-card">
      <ul className="divide-y">
        {tree.map((node) => (
          <TreeRow
            key={node.id}
            node={node}
            parentName={null}
            depth={0}
            canWrite={canWrite}
            onEditDepartment={onEditDepartment}
            onDeleteDepartment={onDeleteDepartment}
          />
        ))}
      </ul>
    </div>
  );
}
