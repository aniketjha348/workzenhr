package com.workzenhr.modules.billing.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import org.junit.jupiter.api.Test;

/**
 * Signup checkout is intentionally disabled: self-serve signup only provisions
 * the free plan, and paid plans are purchased from the tenant Billing surface
 * after a verified gateway payment. The endpoint must never create an order.
 */
class RazorpayOrderServiceImplTest {

    @Test
    void signupCheckoutIsDisabledAndNeverTouchesTheGateway() {
        RazorpayService gateway = mock(RazorpayService.class);
        RazorpayOrderServiceImpl service =
                new RazorpayOrderServiceImpl(mock(PlanRepository.class), gateway);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createRazorpaySignupOrder(
                        new RazorpayOrderRequest("professional", 3)));

        assertEquals("SIGNUP_CHECKOUT_DISABLED", ex.errorCode());
        assertEquals(422, ex.status());
        verifyNoInteractions(gateway);
    }

    @Test
    void legacyNoArgConstructionAlsoFailsClosed() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> new RazorpayOrderServiceImpl()
                        .createRazorpaySignupOrder(new RazorpayOrderRequest("starter", 1)));

        assertEquals("SIGNUP_CHECKOUT_DISABLED", ex.errorCode());
        assertEquals(422, ex.status());
    }
}
