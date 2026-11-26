// ApiError lives in its own module so low-level helpers (auth, storage, payroll)
// can throw a typed HTTP error without importing the whole API layer — which
// would create an import cycle through api.ts → auth.ts.
export class ApiError extends Error {
  constructor(public status: number, message: string, public code?: string) {
    super(message)
    this.name = "ApiError"
  }
}
