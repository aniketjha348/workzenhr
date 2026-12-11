// Assets module DTOs (split from `@/lib/types` per plan §6 — the `Assets`
// section moves here verbatim; `@/lib/types` is not edited in this wave and
// its copy is deleted when the types split lands in W23).

export interface AssetDTO {
  id: string;
  name: string;
  category: string;
  serialNumber: string | null;
  make: string | null;
  model: string | null;
  purchaseDate: string | null;
  value: number | null;
  status: string; // AVAILABLE | ASSIGNED | RETIRED
  notes: string | null;
  assignedToEmployeeId?: string | null;
  assignedToName?: string | null;
  assignedAt?: string | null;
  assignmentCount?: number;
}
