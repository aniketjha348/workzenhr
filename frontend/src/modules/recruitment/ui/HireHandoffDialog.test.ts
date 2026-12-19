import { describe, expect, it } from "bun:test";
import { splitCandidateName } from "./HireHandoffDialog";

describe("splitCandidateName", () => {
  it("splits the first token from the remainder", () => {
    expect(splitCandidateName("Ananya Rao")).toEqual({ firstName: "Ananya", lastName: "Rao" });
    expect(splitCandidateName("  Ananya  Krishna   Rao ")).toEqual({ firstName: "Ananya", lastName: "Krishna   Rao" });
  });

  it("keeps a single-token name as the first name", () => {
    expect(splitCandidateName("Ananya")).toEqual({ firstName: "Ananya", lastName: "" });
    expect(splitCandidateName("   ")).toEqual({ firstName: "", lastName: "" });
  });
});
