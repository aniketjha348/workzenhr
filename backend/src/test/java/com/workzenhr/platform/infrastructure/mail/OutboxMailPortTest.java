package com.workzenhr.platform.infrastructure.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.platform.tenant.MailPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Outbox wrapper: retries only transport FAILED sends of non-credential mail,
 * returns the transport's real result, and never turns a failure into success.
 */
class OutboxMailPortTest {

    private MailPort transport;
    private MailOutboxStore store;
    private OutboxMailPort port;

    @BeforeEach
    void setUp() {
        transport = mock(MailPort.class);
        store = mock(MailOutboxStore.class);
        port = new OutboxMailPort(transport, store);
    }

    private static MailPort.MailRequest request(String category) {
        return new MailPort.MailRequest("t1", "user@corp.test", "Subject",
                "<p>html</p>", "text", category);
    }

    @Test
    void sentPassesThroughWithoutQueueing() {
        when(transport.send(any())).thenReturn(MailPort.MailResult.sent());

        MailPort.MailResult result = port.send(request(MailPort.INVITATION));

        assertThat(result.isSent()).isTrue();
        verifyNoInteractions(store);
    }

    @Test
    void failedSendIsQueuedAndTheFailedResultIsReturned() {
        MailPort.MailRequest request = request(MailPort.INVITATION);
        MailPort.MailResult failed = MailPort.MailResult.failed("smtp down");
        when(transport.send(request)).thenReturn(failed);

        MailPort.MailResult result = port.send(request);

        assertThat(result).isEqualTo(failed);
        assertThat(result.isSent()).isFalse();
        verify(store).enqueue(request, "smtp down");
    }

    @Test
    void credentialMailIsNeverQueued() {
        when(transport.send(any())).thenReturn(MailPort.MailResult.failed("smtp down"));

        port.send(request(MailPort.EMAIL_VERIFICATION));
        port.send(request(MailPort.PASSWORD_RESET));

        verifyNoInteractions(store);
    }

    @Test
    void unconfiguredOrInvalidSendsAreNotRetried() {
        when(transport.send(any()))
                .thenReturn(MailPort.MailResult.notConfigured("no transport"))
                .thenReturn(MailPort.MailResult.invalid("bad request"));

        port.send(request(MailPort.INVITATION));
        port.send(request(MailPort.INVITATION));

        verifyNoInteractions(store);
    }

    @Test
    void storeFailureNeverChangesTheTransportResult() {
        MailPort.MailRequest request = request(MailPort.INVITATION);
        when(transport.send(request)).thenReturn(MailPort.MailResult.failed("smtp down"));
        when(store.enqueue(any(), any())).thenThrow(new IllegalStateException("db down"));

        MailPort.MailResult result = port.send(request);

        assertThat(result.status()).isEqualTo(MailPort.MailResult.Status.FAILED);
        assertThat(result.isSent()).isFalse();
    }
}
