"use client";

// Assets — per-row action menu. Split from `AssetsPage.tsx` (behavior-preserving).
import { memo } from "react";
import { MoreHorizontal } from "lucide-react";
import type { AssetDTO } from "@/modules/assets/types";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

// ---------- Row actions menu ----------

export const RowMenu = memo(function RowMenu({
  asset,
  canManage,
  onView,
  onEdit,
  onAllocate,
  onReturn,
  onRetire,
  onDelete,
}: {
  asset: AssetDTO;
  canManage: boolean;
  onView: (asset: AssetDTO) => void;
  onEdit: (asset: AssetDTO) => void;
  onAllocate: (asset: AssetDTO) => void;
  onReturn: (asset: AssetDTO) => void;
  onRetire: (asset: AssetDTO) => void;
  onDelete: (asset: AssetDTO) => void;
}) {
  // The API blocks retire/delete while an asset is actively assigned, so those
  // actions are only offered when they can actually succeed.
  const busy = asset.status === "ASSIGNED";
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className="min-h-11 min-w-11"
          aria-label={`Actions for ${asset.name}`}
        >
          <MoreHorizontal className="h-4 w-4" aria-hidden="true" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-48">
        <DropdownMenuItem onClick={() => onView(asset)}>View details</DropdownMenuItem>
        {canManage && (
          <>
            {asset.status === "AVAILABLE" && <DropdownMenuItem onClick={() => onAllocate(asset)}>Allocate…</DropdownMenuItem>}
            {asset.status === "ASSIGNED" && <DropdownMenuItem onClick={() => onReturn(asset)}>Record return…</DropdownMenuItem>}
            <DropdownMenuItem onClick={() => onEdit(asset)}>Edit</DropdownMenuItem>
            {asset.status === "AVAILABLE" && <DropdownMenuItem onClick={() => onRetire(asset)}>Retire</DropdownMenuItem>}
            {!busy && (
              <>
                <DropdownMenuSeparator />
                <DropdownMenuItem onClick={() => onDelete(asset)} className="text-danger focus:text-danger dark:text-danger">
                  Delete
                </DropdownMenuItem>
              </>
            )}
          </>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
});
