import { afterEach, describe, expect, it } from "bun:test";
import { publicTokenLink, readPublicToken, scrubPublicToken } from "./public-token";

function visit(path: string) {
  window.history.replaceState({}, "", path);
}

afterEach(() => {
  visit("/");
});

describe("public link token transport", () => {
  it("reads the token from the URL fragment", () => {
    visit("/contractor#t=tok-123");
    expect(readPublicToken()).toBe("tok-123");
  });

  it("keeps legacy ?t= query links working", () => {
    visit("/offers/offer-1?t=legacy-token");
    expect(readPublicToken()).toBe("legacy-token");
  });

  it("prefers the fragment over a stale query token", () => {
    visit("/preboarding/pb-1?t=query-token#t=fragment-token");
    expect(readPublicToken()).toBe("fragment-token");
  });

  it("reads #token= alias", () => {
    visit("/contractor#token=alias-token");
    expect(readPublicToken()).toBe("alias-token");
  });

  it("returns an empty string when no token is present", () => {
    visit("/contractor");
    expect(readPublicToken()).toBe("");
  });

  it("scrubs the token from both fragment and query while keeping unrelated parts", () => {
    visit("/offers/offer-1?lang=en&t=secret#t=secret&tab=details");
    scrubPublicToken();
    expect(window.location.pathname).toBe("/offers/offer-1");
    expect(window.location.search).toBe("?lang=en");
    expect(window.location.hash).toBe("#tab=details");
    expect(readPublicToken()).toBe("");
  });

  it("removes an otherwise empty fragment after scrubbing", () => {
    visit("/preboarding/pb-1#t=secret");
    scrubPublicToken();
    expect(window.location.pathname).toBe("/preboarding/pb-1");
    expect(window.location.hash).toBe("");
    expect(readPublicToken()).toBe("");
  });

  it("builds links with the token only in the fragment", () => {
    const link = publicTokenLink("/contractor", "a b/c+d");
    expect(link).toBe("/contractor#t=a%20b%2Fc%2Bd");
    expect(link.split("#")[0]).not.toContain("a b/c+d");
  });
});
