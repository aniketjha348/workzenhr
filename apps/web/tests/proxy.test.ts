import { describe, expect, test } from "bun:test"
import { NextRequest } from "next/server"
import { ADMIN_HOST, WWW_HOST, tenantHost } from "@/lib/host"
import { config, proxy } from "../src/proxy"

describe("subdomain root redirects", () => {
  test("proxy only runs for the root path", () => {
    expect(config.matcher).toBe("/")
  })

  test("admin and tenant roots redirect to login before rendering", () => {
    for (const host of [ADMIN_HOST, tenantHost("acme"), "admin.localhost:3000", "acme.localhost:3000"]) {
      const response = proxy(new NextRequest(`https://${host}/`))
      expect(response.status).toBe(307)
      expect(response.headers.get("location")).toBe(`https://${host}/login`)
    }
  })

  test("marketing roots continue without a redirect", () => {
    for (const host of [WWW_HOST, "localhost:3000", "www.localhost:3000"]) {
      const response = proxy(new NextRequest(`https://${host}/`))
      expect(response.headers.get("x-middleware-next")).toBe("1")
      expect(response.headers.get("location")).toBeNull()
    }
  })
})
