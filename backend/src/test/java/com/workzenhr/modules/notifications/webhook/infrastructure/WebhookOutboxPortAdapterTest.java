package com.workzenhr.modules.notifications.webhook.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.webhook.application.WebhookService;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The producer port must be a faithful delegate: arguments pass through
 * unchanged (tenant from the caller, never derived), and the service's
 * validation propagates so a malformed event rolls back the producer's
 * transaction instead of being silently dropped.
 */
class WebhookOutboxPortAdapterTest {

    private WebhookService webhookService;
    private WebhookOutboxPort port;

    @BeforeEach
    void setUp() {
        webhookService = mock(WebhookService.class);
        port = new WebhookOutboxPortAdapter(webhookService);
    }

    @Test
    void enqueueDelegatesTenantEventAndPayloadUnchanged() {
        port.enqueue("tenant-1", "payroll.run.paid", "{\"runId\":\"r1\"}");

        verify(webhookService).enqueue("tenant-1", "payroll.run.paid", "{\"runId\":\"r1\"}");
    }

    @Test
    void serviceValidationPropagatesInsteadOfBeingSwallowed() {
        when(webhookService.enqueue("tenant-1", "leave.decided", " "))
                .thenThrow(new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "payload is required."));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> port.enqueue("tenant-1", "leave.decided", " "));
        assertEquals(400, ex.status());
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }
}
