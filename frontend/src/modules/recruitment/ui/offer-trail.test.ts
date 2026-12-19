import { describe, expect, it } from "bun:test";
import type { OfferDto } from "@/modules/lifecycle/ui/lifecycle-v14-types";
import {
  effectiveOfferStatus,
  latestOfferByCandidate,
  offerLetterHtml,
  offersForCandidate,
} from "./offer-trail";

const BASE_OFFER: OfferDto = {
  id: "o1",
  candidateRef: "c1",
  employeeId: null,
  candidateName: "Ananya Rao",
  candidateEmail: "ananya@example.com",
  jobTitle: "Backend Engineer",
  templateId: null,
  templateSnapshot: null,
  issuedLetterRequestId: null,
  compSummary: null,
  compDetail: null,
  payScheduleType: "MONTHLY",
  payScheduleAmount: 120000,
  currency: "INR",
  joiningDate: "2026-08-01",
  status: "DRAFT",
  esignStatus: "NOT_REQUESTED",
  expiresAt: null,
  respondedAt: null,
  respondedBy: null,
  responseNote: null,
  supersedesId: null,
  createdBy: "hr@example.com",
  createdAt: "2026-07-01T00:00:00Z",
  updatedAt: "2026-07-01T00:00:00Z",
};

const offer = (over: Partial<OfferDto>): OfferDto => ({ ...BASE_OFFER, ...over });

describe("effectiveOfferStatus", () => {
  it("expires a SENT offer past its expiry without waiting for the server", () => {
    const sent = offer({ status: "SENT", expiresAt: "2026-07-10T00:00:00Z" });
    expect(effectiveOfferStatus(sent, Date.parse("2026-07-11T00:00:00Z"))).toBe("EXPIRED");
    expect(effectiveOfferStatus(sent, Date.parse("2026-07-09T00:00:00Z"))).toBe("SENT");
  });

  it("keeps terminal statuses as recorded", () => {
    expect(effectiveOfferStatus(offer({ status: "ACCEPTED", expiresAt: "2000-01-01T00:00:00Z" }))).toBe("ACCEPTED");
    expect(effectiveOfferStatus(offer({ status: "WITHDRAWN" }))).toBe("WITHDRAWN");
  });
});

describe("offersForCandidate", () => {
  it("keeps only this candidate's offers, newest first", () => {
    const rows = [
      offer({ id: "old", createdAt: "2026-07-01T00:00:00Z" }),
      offer({ id: "other", candidateRef: "c2" }),
      offer({ id: "new", createdAt: "2026-07-05T00:00:00Z" }),
      offer({ id: "no-ref", candidateRef: null }),
    ];
    expect(offersForCandidate(rows, "c1").map((o) => o.id)).toEqual(["new", "old"]);
    expect(offersForCandidate(undefined, "c1")).toEqual([]);
  });
});

describe("latestOfferByCandidate", () => {
  it("prefers the most advanced offer per candidate", () => {
    const rows = [
      offer({ id: "draft", status: "DRAFT" }),
      offer({ id: "sent", status: "SENT" }),
      offer({ id: "accepted", status: "ACCEPTED" }),
      offer({ id: "c2-sent", candidateRef: "c2", status: "SENT" }),
    ];
    const latest = latestOfferByCandidate(rows);
    expect(latest.get("c1")?.id).toBe("accepted");
    expect(latest.get("c2")?.id).toBe("c2-sent");
  });

  it("does not let an expired SENT beat a fresh draft", () => {
    const rows = [
      offer({ id: "expired", status: "SENT", expiresAt: "2000-01-01T00:00:00Z" }),
      offer({ id: "draft", status: "DRAFT" }),
    ];
    expect(latestOfferByCandidate(rows).get("c1")?.id).toBe("draft");
  });

  it("ignores offers without a candidate ref", () => {
    expect(latestOfferByCandidate([offer({ candidateRef: null })]).size).toBe(0);
  });
});

describe("offerLetterHtml", () => {
  it("renders the snapshot and terms, escaping markup from candidate data", () => {
    const html = offerLetterHtml(offer({
      candidateName: "<script>alert(1)</script>",
      templateSnapshot: "Dear candidate,\nWelcome <b>aboard</b>.",
      status: "SENT",
    }));
    expect(html).toContain("&lt;script&gt;alert(1)&lt;/script&gt;");
    expect(html).not.toContain("<script>alert(1)</script>");
    expect(html).toContain("Welcome &lt;b&gt;aboard&lt;/b&gt;.");
    expect(html).toContain("INR 1,20,000");
    expect(html).toContain("Joining date:");
  });

  it("falls back honestly when the template body is missing", () => {
    const html = offerLetterHtml(offer({ templateSnapshot: null, compDetail: null }));
    expect(html).toContain("Offer letter template body is not available");
  });
});
