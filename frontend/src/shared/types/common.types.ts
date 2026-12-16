// WorkZen HR — kernel-shared DTO types (plan §13.4): the types every
// module may import without crossing a module boundary. Module DTOs live
// in modules/<m>/types.ts (W23 split of src/lib/types.ts, plan §6).

export interface ListResponse<T> {
  rows: T[];
  total: number;
  page: number;
  pageSize: number;
}
