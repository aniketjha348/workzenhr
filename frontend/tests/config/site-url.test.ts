import { describe, expect, test } from "bun:test";
import { resolveSiteUrl } from "../../src/config/site-url";

describe("resolveSiteUrl", () => {
  test("uses a non-production placeholder for local development only", () => {
    expect(resolveSiteUrl(undefined, "development")).toBe(
      "https://workzenhr.example",
    );
  });

  test("requires the canonical domain for production builds", () => {
    expect(() => resolveSiteUrl(undefined, "production")).toThrow(
      "the value is required in production",
    );
  });

  test("normalizes a bare production hostname to an HTTPS origin", () => {
    expect(resolveSiteUrl("workzenhr.in", "production")).toBe(
      "https://workzenhr.in",
    );
  });

  test("normalizes an HTTPS origin and removes trailing slashes", () => {
    expect(resolveSiteUrl(" https://workzenhr.in/// ", "production")).toBe(
      "https://workzenhr.in",
    );
  });

  test("rejects HTTP origins in production", () => {
    expect(() => resolveSiteUrl("http://workzenhr.in", "production")).toThrow(
      "production origins must use HTTPS",
    );
  });

  test("rejects reserved placeholder domains in production", () => {
    expect(() =>
      resolveSiteUrl("workzenhr.example", "production"),
    ).toThrow("reserved and local-only hostnames");
  });

  test("rejects paths, query strings and fragments", () => {
    expect(() =>
      resolveSiteUrl("https://workzenhr.in/marketing", "production"),
    ).toThrow("paths, query strings and fragments");
    expect(() =>
      resolveSiteUrl("https://workzenhr.in?preview=1", "production"),
    ).toThrow("paths, query strings and fragments");
    expect(() =>
      resolveSiteUrl("https://workzenhr.in/#section", "production"),
    ).toThrow("paths, query strings and fragments");
  });

  test("rejects embedded credentials and custom production ports", () => {
    expect(() =>
      resolveSiteUrl("https://user:secret@workzenhr.in", "production"),
    ).toThrow("credentials are not allowed");
    expect(() =>
      resolveSiteUrl("https://workzenhr.in:8443", "production"),
    ).toThrow("custom port");
  });

  test("allows an explicit HTTP localhost origin outside production", () => {
    expect(resolveSiteUrl("http://localhost:3000", "development")).toBe(
      "http://localhost:3000",
    );
  });
});
