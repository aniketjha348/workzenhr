import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, path), "utf8")

describe("audit regression guards", () => {
  test("cross-tenant login scan fallback removed", () => {
    const auth = read("apps/web/src/lib/server/auth.ts")
    expect(auth).not.toMatch(/tenant\.findMany\(\{ where: \{ status: "ACTIVE" \} \}\)/)
    expect(auth).toContain('return { ok: false, reason: "INVALID" }')
  })

  test("payroll run creation converts duplicate race to 409", () => {
    // The write path (and its duplicate-race translation) lives in the payroll
    // run service so the worker and the HTTP route behave identically.
    const service = read("apps/web/src/lib/server/payroll-run.ts")
    expect(service).toContain('"P2002"')
    expect(service).toContain("DUPLICATE_RUN")
  })

  test("docker demo-mode defaults are safe", () => {
    const compose = read("infra/docker/docker-compose.yml")
    const dockerfile = read("infra/docker/Dockerfile")
    // Empty, not "false": a production build refuses "true" outright and treats
    // "false" as "real Razorpay", which makes the key trio mandatory at boot.
    expect(compose).toContain("OTP_DEMO_MODE=${OTP_DEMO_MODE:-}")
    expect(compose).toContain("RAZORPAY_MOCK=${RAZORPAY_MOCK:-}")
    expect(compose).not.toContain("OTP_DEMO_MODE=${OTP_DEMO_MODE:-true}")
    expect(compose).not.toContain("RAZORPAY_MOCK=${RAZORPAY_MOCK:-true}")
    expect(compose).toContain("NEXT_PUBLIC_OTP_DEMO_MODE: ${NEXT_PUBLIC_OTP_DEMO_MODE:-false}")
    // Off by default, so a deployment without a bucket fails the boot check
    // instead of quietly losing documents on the container filesystem. The
    // shipped .env.example turns it on for the local stack.
    expect(compose).toContain("ALLOW_LOCAL_DOCUMENT_STORAGE=${ALLOW_LOCAL_DOCUMENT_STORAGE:-false}")
    expect(read("infra/docker/.env.example")).toContain("ALLOW_LOCAL_DOCUMENT_STORAGE=true")
    expect(dockerfile).toContain("ARG NEXT_PUBLIC_OTP_DEMO_MODE=false")
  })

  test("worker bundle filename matches the runtime entrypoint", () => {
    const dockerfile = read("infra/docker/Dockerfile")
    const compose = read("infra/docker/docker-compose.yml")
    const terraform = read("infra/terraform/main.tf")
    // bun build emits dist/worker.js unless --outfile pins the extension; both
    // runtime entrypoints invoke /app/worker.mjs.
    expect(dockerfile).toContain("--outfile=dist/worker.mjs")
    expect(dockerfile).toContain("/app/dist/worker.mjs ./worker.mjs")
    expect(compose).toContain('"/app/worker.mjs"')
    expect(terraform).toContain('"/app/worker.mjs"')
  })

  test("deploy workflow registers a missing worker container", () => {
    const deploy = read(".github/workflows/deploy.yml")
    expect(deploy).toContain("name: Ensure worker container exists")
    expect(deploy).toContain("container-name: worker")
    expect(deploy).toContain('worker.command = ["node", "/app/worker.mjs"]')
  })

  test("404 page uses brand system not dark slate", () => {
    const nf = read("apps/web/src/app/not-found.tsx")
    expect(nf).not.toContain("slate-950")
    expect(nf).toContain("emerald-800")
  })

  test("landing dead exports removed", () => {
    const nav = read("apps/web/src/components/hrms/landing/data-navigation.ts")
    const content = read("apps/web/src/components/hrms/landing/data-content.ts")
    expect(nav).not.toContain("TRUST_MARKERS")
    expect(nav).not.toContain("STATS")
    expect(content).not.toContain("COMMAND_CENTER_POINTS")
    expect(content).not.toContain("CHECKINS")
  })

  test("security headers present", () => {
    const cfg = read("apps/web/next.config.ts")
    expect(cfg).toContain("X-Frame-Options")
    expect(cfg).toContain("X-Content-Type-Options")
    expect(cfg).toContain("ignoreBuildErrors: false")
  })
})