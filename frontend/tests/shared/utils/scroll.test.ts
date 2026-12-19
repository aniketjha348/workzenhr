import { describe, expect, test } from "bun:test";
import { scrollBehaviorFor } from "@/shared/utils/scroll";

describe("scroll behaviour", () => {
  test("uses immediate scrolling when reduced motion is requested", () => {
    expect(scrollBehaviorFor(true)).toBe("auto");
  });

  test("uses smooth scrolling when motion is allowed", () => {
    expect(scrollBehaviorFor(false)).toBe("smooth");
  });
});
