import { describe, expect, it } from "bun:test";
import {
  paymentRetryHint,
  renewalOrderMessage,
  renewalOrderPath,
  type RenewalOrder,
} from "./renewal";

const order: RenewalOrder = {
  orderId: "order_1",
  amountPaise: 149000,
  currency: "INR",
  keyId: "rzp_test_key",
  paymentId: "pay-row-1",
  invoiceNumber: "INV-20261218-ACME-1234ABCD",
};

describe("renewalOrderPath", () => {
  it("points at the subscription renewal order endpoint", () => {
    expect(renewalOrderPath("sub-1")).toBe("/api/v1/platform/subscriptions/sub-1/renew/order");
  });

  it("encodes ids instead of trusting them raw", () => {
    expect(renewalOrderPath("sub 1/../2")).toBe(
      "/api/v1/platform/subscriptions/sub%201%2F..%2F2/renew/order",
    );
  });
});

describe("renewalOrderMessage", () => {
  it("names the invoice, amount and order and states that the webhook confirms", () => {
    const message = renewalOrderMessage(order);
    expect(message).toContain("INV-20261218-ACME-1234ABCD");
    expect(message).toContain("order_1");
    expect(message).toContain("1,490");
    expect(message.toLowerCase()).toContain("webhook");
  });
});

describe("paymentRetryHint", () => {
  it("allows retry only for subscription-linked invoices", () => {
    expect(paymentRetryHint("sub-1")).toBeNull();
    expect(paymentRetryHint(null)).toContain("no linked subscription");
    expect(paymentRetryHint("")).toContain("no linked subscription");
  });
});
