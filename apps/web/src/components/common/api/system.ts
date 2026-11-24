export interface ApiResult<T> {
  ok: boolean;
  data?: T;
  error?: string;
  message?: string;
}

export interface PaginatedResult<T> {
  rows: T[];
  total: number;
  page: number;
  pageSize: number;
}

export interface HealthStatus {
  status: "ok" | "degraded";
  uptimeSeconds: number;
  checkedAt: string;
}
