package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Fail-closed surfaces: Razorpay gateway + signup orders throw
 * {@code PAYMENTS_NOT_CONFIGURED} (503) — never a fake order/key. Seat
 * enforcement is genuinely implemented since Wave BI (foundation
 * {@code EmployeeDirectoryPort} count + subscription limit); the old
 * 501-stub expectations moved to {@link SeatEnforcementServiceImplTest}.
 */
class FailClosedServicesTest {

    private static void assertNotConfigured(Throwable e) {
        BusinessException be = (BusinessException) e;
        assertThat(be.errorCode()).isEqualTo("PAYMENTS_NOT_CONFIGURED");
        assertThat(be.status()).isEqualTo(503);
    }

    @Test
    void razorpayServiceAllMethodsThrowNotConfigured() {
        RazorpayServiceImpl service = new RazorpayServiceImpl();

        assertThatThrownBy(service::razorpayConfigured)
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
        assertThatThrownBy(service::publicKeyId)
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
        assertThatThrownBy(() -> service.createOrder(
                        new CreateRazorpayOrderRequestDTO(10_000, "receipt-1", Map.of())))
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
        assertThatThrownBy(() -> service.fetchPayment("pay_x"))
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
        assertThatThrownBy(() -> service.verifyPaymentSignature("order_x", "pay_x", "sig"))
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
        assertThatThrownBy(() -> service.verifyWebhookSignature("{}", "sig"))
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
    }

    @Test
    void razorpaySignupOrderThrowsNotConfigured() {
        RazorpayOrderServiceImpl service = new RazorpayOrderServiceImpl();

        assertThatThrownBy(() -> service.createRazorpaySignupOrder(
                        new RazorpayOrderRequest("pro", 10)))
                .isInstanceOf(BusinessException.class).satisfies(FailClosedServicesTest::assertNotConfigured);
    }

    @Test
    void seatEnforcementFailsOpenWhenLimitIsUnknown() {
        // No subscription repository wired -> no known limit -> fail OPEN
        // (TS effectiveSeatLimit null parity), never NOT_IMPLEMENTED.
        SeatEnforcementServiceImpl service = new SeatEnforcementServiceImpl();

        assertThat(service.remainingSeats("tenant-1")).isNull();
        service.assertSeatAvailable("tenant-1", 1);
        service.assertSeatAvailableInTx("tenant-1", 1);
    }
}
