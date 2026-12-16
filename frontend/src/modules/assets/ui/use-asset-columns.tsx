"use client";

// Assets register — memoized table columns.
// Split from `AssetsPage.tsx` (behavior-preserving).
import { useMemo } from "react";
import { Badge } from "@/components/ui/badge";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { fmtDate, inr, statusLabel } from "@/shared/utils/format";
import type { AssetDTO } from "@/modules/assets/types";
import { RowMenu } from "./AssetRowMenu";

export function useAssetColumns({
  canManage,
  onView,
  onEdit,
  onAllocate,
  onReturn,
  onRetire,
  onDelete,
}: {
  canManage: boolean;
  onView: (asset: AssetDTO) => void;
  onEdit: (asset: AssetDTO) => void;
  onAllocate: (asset: AssetDTO) => void;
  onReturn: (asset: AssetDTO) => void;
  onRetire: (asset: AssetDTO) => void;
  onDelete: (asset: AssetDTO) => void;
}) {
  // Memoized columns: the only capture is `canManage` (primitive bool)
  // and the stable row-action handlers from the page; every other reference
  // is a module import. Identity therefore survives search keystrokes and
  // pagination. (Hook call stays above the page's `!canRead` return.)
  return useMemo<Column<AssetDTO>[]>(
    () => [
      {
        key: "asset",
        header: "Asset",
        render: (a) => (
          <div className="min-w-0">
            <p className="truncate font-medium">{a.name}</p>
            <p className="text-xs text-muted-foreground">{statusLabel(a.category)}</p>
          </div>
        ),
      },
      {
        key: "serial",
        header: "Serial",
        render: (a) =>
          a.serialNumber ? (
            <Badge variant="outline" className="font-mono text-xs tracking-wide">
              {a.serialNumber}
            </Badge>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
      {
        key: "makeModel",
        header: "Make / model",
        render: (a) => {
          const makeModel = [a.make, a.model].filter(Boolean).join(" ");
          return makeModel ? <span className="text-muted-foreground">{makeModel}</span> : <span className="text-muted-foreground">—</span>;
        },
      },
      {
        key: "value",
        header: "Value",
        className: "text-right",
        render: (a) =>
          a.value != null ? <span className="tabular-nums">{inr(a.value)}</span> : <span className="text-muted-foreground">—</span>,
      },
      { key: "status", header: "Status", render: (a) => <StatusBadge value={a.status} /> },
      {
        key: "assignedTo",
        header: "Assigned to",
        render: (a) =>
          a.assignedToName ? (
            <div className="flex items-center gap-2.5">
              <UserAvatar name={a.assignedToName} className="h-7 w-7" />
              <div className="min-w-0">
                <p className="truncate text-sm font-medium">{a.assignedToName}</p>
                {a.assignedAt && <p className="text-xs text-muted-foreground">since {fmtDate(a.assignedAt)}</p>}
              </div>
            </div>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
      {
        key: "actions",
        header: "",
        className: "w-10",
        render: (a) => (
          <div onClick={(e) => e.stopPropagation()}>
            <RowMenu
              asset={a}
              canManage={canManage}
              onView={onView}
              onEdit={onEdit}
              onAllocate={onAllocate}
              onReturn={onReturn}
              onRetire={onRetire}
              onDelete={onDelete}
            />
          </div>
        ),
      },
    ],
    [canManage, onView, onEdit, onAllocate, onReturn, onRetire, onDelete]
  );
}
