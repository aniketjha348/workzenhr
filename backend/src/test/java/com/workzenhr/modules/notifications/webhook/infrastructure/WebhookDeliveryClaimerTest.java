package com.workzenhr.modules.notifications.webhook.infrastructure;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookDeliveryClaimerTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    private WebhookDeliveryRepository deliveryRepository;
    private WebhookDeliveryClaimer claimer;

    @BeforeEach
    void setUp() {
        deliveryRepository = mock(WebhookDeliveryRepository.class);
        claimer = new WebhookDeliveryClaimer(deliveryRepository);
    }

    @Test
    void claimWinsTheRowWithABoundedLease() {
        when(deliveryRepository.claim("d1", "tenant-1", DeliveryStatus.PENDING,
                NOW, NOW.plus(WebhookDeliveryClaimer.DEFAULT_LEASE))).thenReturn(1);

        assertTrue(claimer.claim("tenant-1", "d1", NOW));
    }

    @Test
    void claimLosesWhenAnotherWorkerAlreadyLeasedTheRow() {
        when(deliveryRepository.claim(any(), any(), any(), any(), any())).thenReturn(0);

        assertFalse(claimer.claim("tenant-1", "d1", NOW));
    }

    @Test
    void claimRejectsBlankIdsOrMissingClockBeforeTouchingSql() {
        assertFalse(claimer.claim(" ", "d1", NOW));
        assertFalse(claimer.claim("tenant-1", " ", NOW));
        assertFalse(claimer.claim("tenant-1", "d1", null));

        verify(deliveryRepository, never()).claim(any(), any(), any(), any(), any());
    }
}
