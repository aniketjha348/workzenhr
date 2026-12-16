// Assets — shared constants split from `AssetsPage.tsx` (behavior-preserving):
// API base, stable DataTable fallbacks, category/status/return-condition
// options. Pure module (no hooks/browser deps); imported by the assets UI files.

import type { AssetDTO } from "@/modules/assets/types";
import { statusLabel } from "@/shared/utils/format";

export const ASSETS_URL = "/api/v1/tenant/assets";

// Module-stable fallbacks/handlers so DataTable's memo contract holds
// (fresh `?? []` / inline rowKey defeated it on every render).
export const EMPTY_ROWS: AssetDTO[] = [];

export function assetRowKey(a: AssetDTO) {
  return a.id;
}

export const ASSET_CATEGORIES = ["LAPTOP", "MONITOR", "PHONE", "FURNITURE", "ACCESSORY", "SOFTWARE", "OTHER"] as const;

export const CATEGORY_OPTIONS = ASSET_CATEGORIES.map((c) => ({ value: c, label: statusLabel(c) }));

export const STATUS_OPTIONS = [
  { value: "AVAILABLE", label: "Available" },
  { value: "ASSIGNED", label: "Assigned" },
  { value: "RETIRED", label: "Retired" },
];

export const RETURN_CONDITIONS = ["GOOD", "DAMAGED", "LOST"] as const;
