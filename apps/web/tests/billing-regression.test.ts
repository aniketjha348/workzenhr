import { afterEach, describe, expect, test } from "bun:test"
import { isCapturedPaymentForOrder, verifyMockPayment } from "../src/lib/server/razorpay"

const originalMock = process.env.RAZORPAY_MOCK
const originalEnv = process.env.NODE_ENV
const originalAppEnv = process.env.APP_ENV
const originalKeyId = process.env.RAZORPAY_KEY_ID
const originalKeySecret = process.env.RAZORPAY_KEY_SECRET
afterEach(() => {
  if (originalMock === undefined) delete process.env.RAZORPAY_MOCK
  else process.env.RAZORPAY_MOCK = originalMock
  if (originalEnv === undefined) delete process.env.NODE_ENV
  else process.env.NODE_ENV = originalEnv
  if (originalAppEnv === undefined) delete process.env.APP_ENV
  else process.env.APP_ENV = originalAppEnv
  if (originalKeyId === undefined) delete process.env.RAZORPAY_KEY_ID
  else process.env.RAZORPAY_KEY_ID = originalKeyId
  if (originalKeySecret === undefined) delete process.env.RAZORPAY_KEY_SECRET
  else process.env.RAZORPAY_KEY_SECRET = originalKeySecret
})

describe("mock payment containment", () => {
  test("mock signatures are rejected unless explicitly enabled", () => {
    process.env.RAZORPAY_MOCK = "false"
    expect(verifyMockPayment("order_mock_123", "mock_signature")).toBe(false)
    process.env.RAZORPAY_MOCK = "true"
    expect(verifyMockPayment("order_mock_123", "mock_signature")).toBe(true)
    expect(verifyMockPayment("order_real_123", "mock_signature")).toBe(false)
  })

  test("production never implicitly enables mock mode", () => {
    process.env.NODE_ENV = "production"
    process.env.APP_ENV = "production"
    delete process.env.RAZORPAY_MOCK
    delete process.env.RAZORPAY_KEY_ID
    delete process.env.RAZORPAY_KEY_SECRET
    expect(verifyMockPayment("order_mock_123", "mock_signature")).toBe(false)
  })

  test("explicit mock mode is still disabled in production", () => {
    process.env.NODE_ENV = "production"
    process.env.APP_ENV = "production"
    process.env.RAZORPAY_MOCK = "true"
    expect(verifyMockPayment("order_mock_123", "mock_signature")).toBe(false)
  })
})

describe("captured payment validation", () => {
  const expected = { paymentId: "pay_123", orderId: "order_123", amountInr: 499 }

  test("requires captured status and exact provider amount/order binding", () => {
    expect(isCapturedPaymentForOrder({ id: "pay_123", order_id: "order_123", status: "captured", amount: 49900, amount_paid: 49900, currency: "INR" }, expected)).toBe(true)
    expect(isCapturedPaymentForOrder({ id: "pay_123", order_id: "order_123", status: "authorized", amount: 49900, amount_paid: 0, currency: "INR" }, expected)).toBe(false)
    expect(isCapturedPaymentForOrder({ id: "pay_123", order_id: "order_other", status: "captured", amount: 49900, amount_paid: 49900, currency: "INR" }, expected)).toBe(false)
    expect(isCapturedPaymentForOrder({ id: "pay_123", order_id: "order_123", status: "captured", amount: 50000, amount_paid: 50000, currency: "INR" }, expected)).toBe(false)
  })
})
