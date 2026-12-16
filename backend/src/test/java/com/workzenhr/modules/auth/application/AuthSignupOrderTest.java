package com.workzenhr.modules.auth.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.SignupPaymentPort;
import org.junit.jupiter.api.Test;

/** Auth-owned signup order delegates to the billing-side foundation port. */
class AuthSignupOrderTest {

    private static AuthServiceImpl auth() {
        return new AuthServiceImpl(
                mock(TenantUserRepository.class),
                mock(PlatformUserRepository.class),
                mock(TenantRoleRepository.class),
                mock(SessionRepository.class),
                mock(PasswordHasher.class),
                mock(SessionTokenFactory.class),
                mock(CurrentUserProvider.class),
                mock(SessionService.class));
    }

    @Test
    void createRazorpayOrderMapsSignupPortResult() {
        AuthServiceImpl auth = auth();
        auth.setSignupPaymentPort((planKey, seats) -> new SignupPaymentPort.SignupOrder(
                "order_123", 498000L, "INR", "rzp_test_key",
                "professional", "Professional", seats));

        RazorpayOrderResponse response = auth.createRazorpayOrder(
                new RazorpayOrderRequest("professional", 2));

        assertEquals("order_123", response.orderId());
        assertEquals(498000L, response.amount());
        assertEquals("INR", response.currency());
        assertEquals("rzp_test_key", response.keyId());
        assertEquals("professional", response.plan().key());
        assertEquals("Professional", response.plan().name());
        assertEquals(2, response.seats());
    }

    @Test
    void invalidRequestIs422BeforeCallingPort() {
        AuthServiceImpl auth = auth();
        auth.setSignupPaymentPort((planKey, seats) -> {
            throw new AssertionError("port must not be called");
        });

        BusinessException blankPlan = assertThrows(BusinessException.class,
                () -> auth.createRazorpayOrder(new RazorpayOrderRequest(" ", 1)));
        assertEquals("VALIDATION_FAILED", blankPlan.errorCode());
        assertEquals(422, blankPlan.status());

        BusinessException missingSeats = assertThrows(BusinessException.class,
                () -> auth.createRazorpayOrder(new RazorpayOrderRequest("pro", null)));
        assertEquals("VALIDATION_FAILED", missingSeats.errorCode());
    }

    @Test
    void missingPortKeepsLegacyUnavailable503() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> auth().createRazorpayOrder(new RazorpayOrderRequest("pro", 1)));
        assertEquals(503, ex.status());
    }
}
