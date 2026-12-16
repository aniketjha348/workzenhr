package com.workzenhr.modules.billing.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Signup checkout order: server-side plan pricing, free-plan reject, fail-closed gateway. */
class RazorpayOrderServiceImplTest {

    private final PlanRepository planRepository = mock(PlanRepository.class);
    private final RazorpayService razorpayService = mock(RazorpayService.class);

    private static Plan plan(String key, String name, int perSeatMonthlyPaise, int priceMonthly,
                             boolean active) {
        Plan plan = new Plan();
        plan.setId("plan-" + key);
        plan.setKey(key);
        plan.setName(name);
        plan.setPerSeatMonthlyPaise(perSeatMonthlyPaise);
        plan.setPriceMonthly(priceMonthly);
        plan.setActive(active);
        return plan;
    }

    @Test
    void pricesOrderFromCanonicalPerSeatPaiseTimesSeats() {
        when(planRepository.findByKey("professional"))
                .thenReturn(Optional.of(plan("professional", "Professional", 24900, 249, true)));
        when(razorpayService.createOrder(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new RazorpayOrderDTO("order_1", 74700L, "INR", "created", null));
        when(razorpayService.publicKeyId()).thenReturn("rzp_test_key");
        RazorpayOrderServiceImpl service = new RazorpayOrderServiceImpl(planRepository, razorpayService);

        RazorpaySignupOrderResponseDTO response = service.createRazorpaySignupOrder(
                new RazorpayOrderRequest(" Professional ", 3));

        ArgumentCaptor<CreateRazorpayOrderRequestDTO> captor =
                ArgumentCaptor.forClass(CreateRazorpayOrderRequestDTO.class);
        verify(razorpayService).createOrder(captor.capture());
        CreateRazorpayOrderRequestDTO sent = captor.getValue();
        assertEquals(74700L, sent.amountPaise());
        assertTrue(sent.receipt().startsWith("signup_"));
        assertEquals("professional", sent.notes().get("planKey"));
        assertEquals("3", sent.notes().get("seats"));

        assertEquals("order_1", response.orderId());
        assertEquals(74700L, response.amount());
        assertEquals("INR", response.currency());
        assertEquals("rzp_test_key", response.keyId());
        assertEquals("professional", response.plan().key());
        assertEquals("Professional", response.plan().name());
        assertEquals(3, response.seats());
    }

    @Test
    void fallsBackToLegacyRupeePriceWhenCanonicalPaiseIsZero() {
        when(planRepository.findByKey("business"))
                .thenReturn(Optional.of(plan("business", "Business", 0, 249, true)));
        when(razorpayService.createOrder(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new RazorpayOrderDTO("order_2", 49800L, "INR", "created", null));
        when(razorpayService.publicKeyId()).thenReturn("rzp_test_key");
        RazorpayOrderServiceImpl service = new RazorpayOrderServiceImpl(planRepository, razorpayService);

        service.createRazorpaySignupOrder(new RazorpayOrderRequest("business", 2));

        ArgumentCaptor<CreateRazorpayOrderRequestDTO> captor =
                ArgumentCaptor.forClass(CreateRazorpayOrderRequestDTO.class);
        verify(razorpayService).createOrder(captor.capture());
        assertEquals(49800L, captor.getValue().amountPaise());
    }

    @Test
    void unknownOrInactivePlanIs404AndFreePlanIs422() {
        when(planRepository.findByKey("missing")).thenReturn(Optional.empty());
        when(planRepository.findByKey("inactive"))
                .thenReturn(Optional.of(plan("inactive", "Inactive", 9900, 99, false)));
        when(planRepository.findByKey("starter"))
                .thenReturn(Optional.of(plan("starter", "Starter", 0, 0, true)));
        RazorpayOrderServiceImpl service = new RazorpayOrderServiceImpl(planRepository, razorpayService);

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.createRazorpaySignupOrder(new RazorpayOrderRequest("missing", 1)));
        assertEquals("PLAN_NOT_FOUND", missing.errorCode());
        assertEquals(404, missing.status());

        BusinessException inactive = assertThrows(BusinessException.class,
                () -> service.createRazorpaySignupOrder(new RazorpayOrderRequest("inactive", 1)));
        assertEquals("PLAN_NOT_FOUND", inactive.errorCode());

        BusinessException free = assertThrows(BusinessException.class,
                () -> service.createRazorpaySignupOrder(new RazorpayOrderRequest("starter", 1)));
        assertEquals("FREE_PLAN", free.errorCode());
        assertEquals(422, free.status());
    }

    @Test
    void unconfiguredGatewayStaysFailClosed503() {
        when(planRepository.findByKey("professional"))
                .thenReturn(Optional.of(plan("professional", "Professional", 24900, 249, true)));
        RazorpayOrderServiceImpl service = new RazorpayOrderServiceImpl(
                planRepository, new RazorpayServiceImpl());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createRazorpaySignupOrder(new RazorpayOrderRequest("professional", 2)));
        assertEquals("PAYMENTS_NOT_CONFIGURED", ex.errorCode());
        assertEquals(503, ex.status());
    }

    @Test
    void legacyNoArgConstructionStillFailsClosed() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> new RazorpayOrderServiceImpl()
                        .createRazorpaySignupOrder(new RazorpayOrderRequest("pro", 5)));
        assertEquals("PAYMENTS_NOT_CONFIGURED", ex.errorCode());
        assertEquals(503, ex.status());
    }
}
