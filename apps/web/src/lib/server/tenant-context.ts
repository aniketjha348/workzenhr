import { AsyncLocalStorage } from "node:async_hooks"

const tenantContext = new AsyncLocalStorage<string>()

export function runWithTenantContext<T>(tenantId: string, callback: () => T): T {
  return tenantContext.run(tenantId, callback)
}

export function currentTenantId(): string | undefined {
  return tenantContext.getStore()
}
