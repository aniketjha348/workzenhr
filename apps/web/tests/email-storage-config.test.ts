import { afterEach, describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { emailConfigured, smtpConfigured } from "../src/lib/server/mailer"
import { storageBucketName } from "../src/lib/server/storage"

const ENV_KEYS = [
  "SMTP_HOST",
  "S3_BUCKET",
  "S3_BUCKET_NAME",
  "OTP_AWS_SES_REGION",
  "AWS_REGION",
] as const

const saved = Object.fromEntries(ENV_KEYS.map((key) => [key, process.env[key]]))

function setEnv(patch: Partial<Record<(typeof ENV_KEYS)[number], string>>) {
  for (const key of ENV_KEYS) delete process.env[key]
  Object.assign(process.env, patch)
}

afterEach(() => {
  for (const key of ENV_KEYS) {
    if (saved[key] === undefined) delete process.env[key]
    else process.env[key] = saved[key]
  }
})

describe("transactional mail configuration", () => {
  test("SMTP_HOST enables SMTP delivery", () => {
    setEnv({ SMTP_HOST: "smtp.example.com" })
    expect(smtpConfigured()).toBe(true)
    expect(emailConfigured()).toBe(true)
  })

  test("SES region alone is enough because IAM roles supply credentials", () => {
    setEnv({ OTP_AWS_SES_REGION: "ap-south-1" })
    expect(smtpConfigured()).toBe(false)
    expect(emailConfigured()).toBe(true)
  })

  test("no transport leaves email unconfigured", () => {
    setEnv({})
    expect(smtpConfigured()).toBe(false)
    expect(emailConfigured()).toBe(false)
  })

  test("the mailer actually uses nodemailer and the SMTP_* variables", () => {
    const source = readFileSync(join(import.meta.dir, "..", "src", "lib", "server", "mailer.ts"), "utf8")
    expect(source).toContain('from "nodemailer"')
    for (const key of ["SMTP_HOST", "SMTP_PORT", "SMTP_USER", "SMTP_PASSWORD", "SMTP_SECURE", "SMTP_FROM"]) {
      expect(source).toContain(key)
    }
  })
})

describe("document storage configuration", () => {
  test("S3_BUCKET_NAME and S3_BUCKET are both accepted", () => {
    setEnv({ S3_BUCKET_NAME: "primary-bucket" })
    expect(storageBucketName()).toBe("primary-bucket")
    setEnv({ S3_BUCKET: "prod-bucket" })
    expect(storageBucketName()).toBe("prod-bucket")
    setEnv({ S3_BUCKET_NAME: "local-bucket", S3_BUCKET: "prod-bucket" })
    expect(storageBucketName()).toBe("local-bucket")
  })

  test("no bucket means local storage fallback", () => {
    setEnv({})
    expect(storageBucketName()).toBe("")
  })

  test("S3 commands use the resolved bucket and honour S3_* credentials/endpoint", () => {
    const source = readFileSync(join(import.meta.dir, "..", "src", "lib", "server", "storage.ts"), "utf8")
    expect(source).not.toContain("Bucket: process.env.S3_BUCKET_NAME")
    expect(source).toContain("S3_ACCESS_KEY_ID")
    expect(source).toContain("S3_SECRET_ACCESS_KEY")
    expect(source).toContain("S3_ENDPOINT")
    expect(source).toContain("forcePathStyle")
  })
})
