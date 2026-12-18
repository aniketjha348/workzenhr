package com.workzenhr.modules.notifications.webhook.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.notifications.webhook.domain.DeliveryStatus;
import com.workzenhr.modules.notifications.webhook.domain.WebhookDelivery;
import com.workzenhr.modules.notifications.webhook.domain.WebhookSubscription;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookDeliveryClaimer;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookDeliveryRepository;
import com.workzenhr.modules.notifications.webhook.infrastructure.WebhookSubscriptionRepository;
import java.lang.reflect.RecordComponent;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

class WebhookServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String SECRET = "test-signing-secret";

    private WebhookSubscriptionRepository subscriptionRepository;
    private WebhookDeliveryRepository deliveryRepository;
    private WebhookHttpTransport transport;
    private WebhookDeliveryClaimer deliveryClaimer;
    private WebhookServiceImpl service;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(WebhookSubscriptionRepository.class);
        deliveryRepository = mock(WebhookDeliveryRepository.class);
        transport = mock(WebhookHttpTransport.class);
        deliveryClaimer = mock(WebhookDeliveryClaimer.class);
        when(deliveryClaimer.claim(any(), any(), any())).thenReturn(true);
        service = new WebhookServiceImpl(subscriptionRepository, deliveryRepository, transport,
                deliveryClaimer, Clock.fixed(NOW, ZoneOffset.UTC));
        when(subscriptionRepository.save(any(WebhookSubscription.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(deliveryRepository.save(any(WebhookDelivery.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private static WebhookSubscription subscription(String id, String tenantId) {
        WebhookSubscription s = new WebhookSubscription(
                tenantId, "hooks", "leave.requested", "https://93.184.216.34/leave", SECRET, "user-1");
        s.setId(id);
        return s;
    }

    private static WebhookDelivery delivery(String id, String tenantId, String subscriptionId) {
        WebhookDelivery d = new WebhookDelivery(tenantId, subscriptionId, "leave.requested", "{\"id\":1}");
        d.setId(id);
        d.setNextAttemptAt(NOW.minusSeconds(60));
        return d;
    }

    // ------------------------------------------------------------ create

    @Test
    void createGeneratesSecretReturnsItOnceAndStoresItServerSide() {
        WebhookSubscriptionCreated created = service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest("Leave hooks", "leave.requested",
                        "https://93.184.216.34/leave"));

        assertNotNull(created.signingSecret());
        assertEquals(64, created.signingSecret().length());
        assertTrue(created.signingSecret().matches("[0-9a-f]{64}"));
        assertTrue(created.subscription().active());
        assertEquals("leave.requested", created.subscription().eventType());

        ArgumentCaptor<WebhookSubscription> captor = ArgumentCaptor.forClass(WebhookSubscription.class);
        verify(subscriptionRepository).save(captor.capture());
        WebhookSubscription saved = captor.getValue();
        assertEquals(created.signingSecret(), saved.getSigningSecret());
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("user-1", saved.getCreatedBy());
        assertTrue(saved.isActive());
    }

    @Test
    void createAcceptsHttpsAndLoopbackHttp() {
        assertNotNull(service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://93.184.216.34/hook")));
        assertNotNull(service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "http://localhost:9090/hook")));
        assertNotNull(service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "http://127.0.0.1:9090/hook")));
    }

    @Test
    void createRejectsHttpsToLoopbackPrivateLinkLocalAndAnyLocalTargets() {
        List<String> ssrfTargets = List.of(
                "https://127.0.0.1/hook",
                "https://10.0.0.9/hook",
                "https://192.168.1.1/hook",
                "https://172.16.0.9/hook",
                "https://169.254.169.254/hook",
                "https://[::1]/hook",
                "https://0.0.0.0/hook",
                "https://localhost/hook");
        for (String targetUrl : ssrfTargets) {
            BusinessException ex = assertThrows(BusinessException.class, () -> service.createSubscription(
                    "tenant-1", "user-1",
                    new CreateWebhookSubscriptionRequest(null, "a.b", targetUrl)),
                    "https target must be rejected: " + targetUrl);
            assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
            assertEquals(400, ex.status());
        }
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void createAcceptsHttpsToPublicIpLiteralWithoutDns() {
        assertNotNull(service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://93.184.216.34/hook")));
    }

    @Test
    void publicTargetAddressSeamRejectsMixedPublicAndPrivateResolutions() throws UnknownHostException {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[] {
                        InetAddress.getByName("93.184.216.34"),
                        InetAddress.getByName("10.0.0.9") }));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
    }

    @Test
    void publicTargetAddressSeamAcceptsAllPublicResolutions() throws UnknownHostException {
        InetAddress[] resolved = new InetAddress[] {
                InetAddress.getByName("93.184.216.34"),
                InetAddress.getByName("8.8.8.8") };
        assertDoesNotThrow(() -> WebhookServiceImpl.assertPublicTargetAddresses(resolved));
    }

    @Test
    void publicTargetAddressSeamRejectsEmptyAndNullResolutions() {
        assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[0]));
        assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(null));
    }

    @Test
    void createRejectsHttpsToIpv6UniqueLocalTarget() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createSubscription(
                "tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://[fc00::1]/hook")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void createRejectsHttpsToCgnatSharedTarget() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createSubscription(
                "tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://100.64.0.1/hook")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void createRejectsHttpsToMulticastTarget() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createSubscription(
                "tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://224.0.0.1/hook")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void publicTargetAddressSeamRejectsIpv4MappedPrivateAddress() throws UnknownHostException {
        assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[] {
                        InetAddress.getByName("::ffff:10.0.0.1") }));
    }

    @Test
    void publicTargetAddressSeamRejectsRawIpv4MappedPrivateAndCgnatAddresses() throws UnknownHostException {
        // Raw 16-byte IPv4-mapped forms (as an Inet6Address): the defensive
        // byte-prefix branch must catch these even if a resolver ever hands
        // back the un-normalized Inet6 shape.
        InetAddress mappedPrivate = InetAddress.getByAddress(
                new byte[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 10, 0, 0, 9});
        InetAddress mappedCgnat = InetAddress.getByAddress(
                new byte[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 100, 64, 0, 1});
        InetAddress mappedPublic = InetAddress.getByAddress(
                new byte[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 93, -72, -40, 34});
        assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[] {mappedPrivate}));
        assertThrows(BusinessException.class,
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[] {mappedCgnat}));
        assertDoesNotThrow(
                () -> WebhookServiceImpl.assertPublicTargetAddresses(new InetAddress[] {mappedPublic}));
    }

    @Test
    void createRejectsPlainHttpToPublicHost() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createSubscription(
                "tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "http://example.com/hook")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        assertEquals(400, ex.status());
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void createRejectsNonHttpSchemesAndHostlessUrls() {
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "ftp://example.com/hook")));
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "/relative/path")));
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "a.b", "https://")));
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void createRejectsMalformedEventTypes() {
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "leave requested", "https://example.com/h")));
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, "1bad.start", "https://example.com/h")));
        assertThrows(BusinessException.class, () -> service.createSubscription("tenant-1", "user-1",
                new CreateWebhookSubscriptionRequest(null, " ", "https://example.com/h")));
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    // ------------------------------------------------------------ list / disable

    @Test
    void listIsTenantScopedAndViewHasNoSecretComponent() {
        when(subscriptionRepository.findByTenantIdOrderByCreatedAtDesc("tenant-1"))
                .thenReturn(List.of(subscription("s1", "tenant-1")));

        List<WebhookSubscriptionView> views = service.listSubscriptions("tenant-1");

        assertEquals(1, views.size());
        assertEquals("s1", views.get(0).id());
        for (RecordComponent component : WebhookSubscriptionView.class.getRecordComponents()) {
            assertFalse(component.getName().toLowerCase().contains("secret"),
                    "read view must never carry the signing secret");
        }
        verify(subscriptionRepository).findByTenantIdOrderByCreatedAtDesc("tenant-1");
    }

    @Test
    void disableForeignTenantSubscriptionIsNotFound() {
        when(subscriptionRepository.findByIdAndTenantId("s-other", "tenant-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.disableSubscription("tenant-1", "s-other"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        verify(subscriptionRepository, never()).save(any(WebhookSubscription.class));
    }

    @Test
    void disableIsIdempotentAndPersistsOnce() {
        WebhookSubscription sub = subscription("s1", "tenant-1");
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(sub));

        WebhookSubscriptionView first = service.disableSubscription("tenant-1", "s1");
        WebhookSubscriptionView second = service.disableSubscription("tenant-1", "s1");

        assertFalse(first.active());
        assertFalse(second.active());
        verify(subscriptionRepository, times(1)).save(sub);
    }

    // ------------------------------------------------------------ deliveries read

    @Test
    void listDeliveriesMapsHealthFieldsAndNeverCarriesPayload() {
        WebhookDelivery failed = delivery("d1", "tenant-1", "s1");
        failed.setStatus(DeliveryStatus.FAILED);
        failed.setAttemptCount(5);
        failed.setLastError("HTTP 500 from webhook receiver");
        failed.setLastResponseStatus(500);
        failed.setLastAttemptAt(NOW);
        failed.setDeliveredAt(null);
        WebhookDelivery foreign = delivery("d9", "tenant-2", "s1");
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(deliveryRepository.findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("s1"), any(Pageable.class)))
                .thenReturn(List.of(failed, foreign));

        List<WebhookDeliveryView> views = service.listDeliveries("tenant-1", "s1", 10);

        assertEquals(1, views.size(), "another tenant's row must never surface");
        WebhookDeliveryView view = views.get(0);
        assertEquals("d1", view.id());
        assertEquals("s1", view.subscriptionId());
        assertEquals("leave.requested", view.eventType());
        assertEquals("FAILED", view.status());
        assertEquals(5, view.attemptCount());
        assertEquals("HTTP 500 from webhook receiver", view.lastError());
        assertEquals(500, view.lastResponseStatus());
        assertEquals(NOW, view.lastAttemptAt());
        assertNull(view.deliveredAt());
        for (RecordComponent component : WebhookDeliveryView.class.getRecordComponents()) {
            assertFalse(component.getName().toLowerCase().contains("payload"),
                    "delivery read view must never carry the payload");
        }
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(deliveryRepository).findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("s1"), pageableCaptor.capture());
        assertEquals(10, pageableCaptor.getValue().getPageSize());
    }

    @Test
    void listDeliveriesForeignSubscriptionIsNotFound() {
        when(subscriptionRepository.findByIdAndTenantId("s-other", "tenant-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listDeliveries("tenant-1", "s-other", 10));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        verify(deliveryRepository, never()).findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(
                any(), any(), any(Pageable.class));
    }

    // ------------------------------------------------------------ enqueue

    @Test
    void enqueueCreatesOnePendingRowPerActiveSubscription() {
        when(subscriptionRepository.findByTenantIdAndEventTypeAndActiveTrue("tenant-1", "leave.requested"))
                .thenReturn(List.of(subscription("s1", "tenant-1"), subscription("s2", "tenant-1")));

        int created = service.enqueue("tenant-1", "leave.requested", "{\"id\":1}");

        assertEquals(2, created);
        ArgumentCaptor<WebhookDelivery> captor = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveryRepository, times(2)).save(captor.capture());
        for (WebhookDelivery row : captor.getAllValues()) {
            assertEquals("tenant-1", row.getTenantId());
            assertEquals(DeliveryStatus.PENDING, row.getStatus());
            assertEquals(0, row.getAttemptCount());
            assertEquals("leave.requested", row.getEventType());
            assertEquals("{\"id\":1}", row.getPayload());
            assertNotNull(row.getNextAttemptAt());
        }
    }

    @Test
    void enqueueWithNoSubscribersIsZeroNotAnError() {
        when(subscriptionRepository.findByTenantIdAndEventTypeAndActiveTrue("tenant-1", "leave.requested"))
                .thenReturn(List.of());

        assertEquals(0, service.enqueue("tenant-1", "leave.requested", "{}"));
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void enqueueRejectsBlankPayload() {
        assertThrows(BusinessException.class, () -> service.enqueue("tenant-1", "leave.requested", " "));
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    // ------------------------------------------------------------ deliver

    @Test
    void deliverSuccessSignsPayloadAndRecordsDelivery() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(200));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.attempted());
        assertEquals(1, result.succeeded());
        assertEquals(0, result.retryScheduled());
        assertEquals(0, result.failed());

        ArgumentCaptor<WebhookHttpTransport.Request> captor =
                ArgumentCaptor.forClass(WebhookHttpTransport.Request.class);
        verify(transport).post(captor.capture());
        WebhookHttpTransport.Request sent = captor.getValue();
        assertEquals("https://93.184.216.34/leave", sent.url());
        assertEquals("leave.requested", sent.eventType());
        assertEquals("d1", sent.deliveryId());
        assertEquals("{\"id\":1}", sent.payload());
        assertEquals(WebhookSigner.hmacSha256Hex(SECRET, "{\"id\":1}"), sent.signature());

        assertEquals(DeliveryStatus.SUCCEEDED, row.getStatus());
        assertEquals(1, row.getAttemptCount());
        assertEquals(NOW, row.getDeliveredAt());
        assertEquals(NOW, row.getLastAttemptAt());
        assertNull(row.getNextAttemptAt());
        assertEquals(200, row.getLastResponseStatus());
        assertNull(row.getLastError());
        verify(deliveryRepository).save(row);
    }

    @Test
    void deliverHttp500RecordsFailureAndSchedulesBackoff() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(500));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.attempted());
        assertEquals(0, result.succeeded());
        assertEquals(1, result.retryScheduled());
        assertEquals(0, result.failed());
        assertEquals(DeliveryStatus.PENDING, row.getStatus());
        assertEquals(1, row.getAttemptCount());
        assertEquals(500, row.getLastResponseStatus());
        assertTrue(row.getLastError().contains("500"));
        assertEquals(NOW.plus(Duration.ofMinutes(2)), row.getNextAttemptAt());
        assertNull(row.getDeliveredAt());
    }

    @Test
    void deliverTransportExceptionIsRecordedAsFailure() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenThrow(new IllegalStateException("connection refused"));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.retryScheduled());
        assertEquals(DeliveryStatus.PENDING, row.getStatus());
        assertEquals(1, row.getAttemptCount());
        assertTrue(row.getLastError().contains("IllegalStateException"));
        assertTrue(row.getLastError().contains("connection refused"));
        assertEquals(NOW.plus(Duration.ofMinutes(2)), row.getNextAttemptAt());
        assertNull(row.getLastResponseStatus());
    }

    @Test
    void fifthFailureExhaustsAttemptBudgetAndFailsTerminally() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        row.setAttemptCount(WebhookServiceImpl.MAX_ATTEMPTS - 1);
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(503));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.failed());
        assertEquals(0, result.retryScheduled());
        assertEquals(DeliveryStatus.FAILED, row.getStatus());
        assertEquals(WebhookServiceImpl.MAX_ATTEMPTS, row.getAttemptCount());
        assertNull(row.getNextAttemptAt());
    }

    @Test
    void alreadyExhaustedRowFailsWithoutSpendingAnHttpCall() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        row.setAttemptCount(WebhookServiceImpl.MAX_ATTEMPTS);
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.failed());
        assertEquals(DeliveryStatus.FAILED, row.getStatus());
        assertNull(row.getNextAttemptAt());
        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
    }

    @Test
    void inactiveSubscriptionFailsDeliveryTerminallyWithoutHttp() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        WebhookSubscription sub = subscription("s1", "tenant-1");
        sub.setActive(false);
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(sub));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(1, result.failed());
        assertEquals(DeliveryStatus.FAILED, row.getStatus());
        assertTrue(row.getLastError().contains("inactive"));
        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
    }

    @Test
    void deliverToPrivateHttpsTargetPostsNothingAndRecordsFailure() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        WebhookSubscription sub = new WebhookSubscription(
                "tenant-1", "hooks", "leave.requested", "https://10.0.0.9/hook", SECRET, "user-1");
        sub.setId("s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(sub));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(200));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
        assertEquals(1, result.attempted());
        assertEquals(0, result.succeeded());
        assertEquals(1, result.retryScheduled());
        assertEquals(0, result.failed());
        assertEquals(DeliveryStatus.PENDING, row.getStatus());
        assertEquals(1, row.getAttemptCount());
        assertEquals(NOW, row.getLastAttemptAt());
        assertTrue(row.getLastError().contains("targetUrl"), "lastError=" + row.getLastError());
        assertEquals(NOW.plus(Duration.ofMinutes(2)), row.getNextAttemptAt());
        assertNull(row.getDeliveredAt());
        assertNull(row.getLastResponseStatus());
        verify(deliveryRepository).save(row);
    }

    @Test
    void deliverBatchContinuesPastPrivateTargetAndPostsToPublicTarget() {
        WebhookDelivery privateRow = delivery("d1", "tenant-1", "s-private");
        WebhookDelivery publicRow = delivery("d2", "tenant-1", "s-public");
        WebhookSubscription privateSub = new WebhookSubscription(
                "tenant-1", "hooks", "leave.requested", "https://10.0.0.9/hook", SECRET, "user-1");
        privateSub.setId("s-private");
        WebhookSubscription publicSub = new WebhookSubscription(
                "tenant-1", "hooks", "leave.requested", "https://93.184.216.34/hook", SECRET, "user-1");
        publicSub.setId("s-public");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(privateRow, publicRow));
        when(subscriptionRepository.findByIdAndTenantId("s-private", "tenant-1"))
                .thenReturn(Optional.of(privateSub));
        when(subscriptionRepository.findByIdAndTenantId("s-public", "tenant-1"))
                .thenReturn(Optional.of(publicSub));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(200));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(2, result.attempted());
        assertEquals(1, result.succeeded());
        assertEquals(1, result.retryScheduled());
        assertEquals(0, result.failed());

        ArgumentCaptor<WebhookHttpTransport.Request> captor =
                ArgumentCaptor.forClass(WebhookHttpTransport.Request.class);
        verify(transport, times(1)).post(captor.capture());
        assertEquals("https://93.184.216.34/hook", captor.getValue().url());
        assertEquals("d2", captor.getValue().deliveryId());

        assertEquals(DeliveryStatus.PENDING, privateRow.getStatus());
        assertEquals(1, privateRow.getAttemptCount());
        assertTrue(privateRow.getLastError().contains("targetUrl"),
                "lastError=" + privateRow.getLastError());
        assertEquals(NOW.plus(Duration.ofMinutes(2)), privateRow.getNextAttemptAt());
        assertNull(privateRow.getLastResponseStatus());
        assertNull(privateRow.getDeliveredAt());

        assertEquals(DeliveryStatus.SUCCEEDED, publicRow.getStatus());
        assertEquals(1, publicRow.getAttemptCount());
        assertEquals(200, publicRow.getLastResponseStatus());
        assertEquals(NOW, publicRow.getDeliveredAt());
        assertNull(publicRow.getNextAttemptAt());
        assertNull(publicRow.getLastError());

        verify(deliveryRepository).save(privateRow);
        verify(deliveryRepository).save(publicRow);
    }

    @Test
    void deliverSkipsRowsOfAnotherTenantEvenIfReturned() {
        WebhookDelivery foreign = delivery("d9", "tenant-2", "s9");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(foreign));

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(0, result.attempted());
        assertEquals(DeliveryStatus.PENDING, foreign.getStatus());
        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void deliverWithNothingDueIsZeroCounts() {
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of());

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(0, result.attempted());
        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
    }

    // ------------------------------------------------- claim / duplicates

    @Test
    void skipsRowWhoseClaimWasLostToAnotherWorker() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(deliveryClaimer.claim("tenant-1", "d1", NOW)).thenReturn(false);

        WebhookDeliverResult result = service.deliverPending("tenant-1", 10);

        assertEquals(0, result.attempted());
        verify(transport, never()).post(any(WebhookHttpTransport.Request.class));
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void overlappingPassesDeliverEachRowOnce() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(200));
        // First pass wins the lease, second pass (same or another node) loses it.
        java.util.concurrent.atomic.AtomicBoolean firstClaim =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        when(deliveryClaimer.claim(any(), any(), any()))
                .thenAnswer(inv -> firstClaim.getAndSet(false));

        WebhookDeliverResult first = service.deliverPending("tenant-1", 10);
        WebhookDeliverResult second = service.deliverPending("tenant-1", 10);

        assertEquals(1, first.succeeded());
        assertEquals(0, second.attempted());
        verify(transport, times(1)).post(any(WebhookHttpTransport.Request.class));
        verify(deliveryRepository, times(1)).save(any(WebhookDelivery.class));
    }

    @Test
    void legacyConstructorWithoutClaimerKeepsSingleWorkerDelivery() {
        WebhookServiceImpl legacy = new WebhookServiceImpl(
                subscriptionRepository, deliveryRepository, transport, Clock.fixed(NOW, ZoneOffset.UTC));
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        when(deliveryRepository.findDue(eq("tenant-1"), eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class)))
                .thenReturn(List.of(row));
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(transport.post(any(WebhookHttpTransport.Request.class)))
                .thenReturn(new WebhookHttpTransport.Response(200));

        WebhookDeliverResult result = legacy.deliverPending("tenant-1", 10);

        assertEquals(1, result.succeeded());
        verify(transport).post(any(WebhookHttpTransport.Request.class));
    }

    // ------------------------------------------------------ retry / health

    @Test
    void retryFailedDeliveryRequeuesWithFreshBudget() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        row.setStatus(DeliveryStatus.FAILED);
        row.setAttemptCount(WebhookServiceImpl.MAX_ATTEMPTS);
        row.setLastError("HTTP 500 from webhook receiver");
        row.setLastResponseStatus(500);
        row.setNextAttemptAt(null);
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(deliveryRepository.findByIdAndTenantId("d1", "tenant-1"))
                .thenReturn(Optional.of(row));

        WebhookDeliveryView view = service.retryDelivery("tenant-1", "s1", "d1");

        assertEquals("PENDING", view.status());
        assertEquals(0, view.attemptCount());
        assertEquals(NOW, view.nextAttemptAt());
        assertNull(view.deliveredAt());
        // Last attempt's evidence stays visible until the next attempt.
        assertEquals("HTTP 500 from webhook receiver", view.lastError());
        assertEquals(500, view.lastResponseStatus());
        verify(deliveryRepository).save(row);
    }

    @Test
    void retryRejectsNonFailedDelivery() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        row.setStatus(DeliveryStatus.SUCCEEDED);
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(deliveryRepository.findByIdAndTenantId("d1", "tenant-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.retryDelivery("tenant-1", "s1", "d1"));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void retryRejectsForeignTenantSubscriptionOrDeliveryAsNotFound() {
        // Foreign subscription id: 404 before any delivery lookup.
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.empty());
        BusinessException foreignSubscription = assertThrows(BusinessException.class,
                () -> service.retryDelivery("tenant-1", "s1", "d1"));
        assertEquals(ErrorCodes.NOT_FOUND, foreignSubscription.errorCode());
        assertEquals(404, foreignSubscription.status());

        // Existing subscription but foreign/missing delivery id: 404.
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(deliveryRepository.findByIdAndTenantId("d1", "tenant-1"))
                .thenReturn(Optional.empty());
        BusinessException foreignDelivery = assertThrows(BusinessException.class,
                () -> service.retryDelivery("tenant-1", "s1", "d1"));
        assertEquals(ErrorCodes.NOT_FOUND, foreignDelivery.errorCode());
        assertEquals(404, foreignDelivery.status());
    }

    @Test
    void retryRejectsDeliveryBelongingToAnotherSubscription() {
        WebhookDelivery row = delivery("d1", "tenant-1", "s-other");
        row.setStatus(DeliveryStatus.FAILED);
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(subscription("s1", "tenant-1")));
        when(deliveryRepository.findByIdAndTenantId("d1", "tenant-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.retryDelivery("tenant-1", "s1", "d1"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        assertEquals(404, ex.status());
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void retryRejectsInactiveSubscription() {
        WebhookSubscription sub = subscription("s1", "tenant-1");
        sub.setActive(false);
        WebhookDelivery row = delivery("d1", "tenant-1", "s1");
        row.setStatus(DeliveryStatus.FAILED);
        when(subscriptionRepository.findByIdAndTenantId("s1", "tenant-1"))
                .thenReturn(Optional.of(sub));
        when(deliveryRepository.findByIdAndTenantId("d1", "tenant-1"))
                .thenReturn(Optional.of(row));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.retryDelivery("tenant-1", "s1", "d1"));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        verify(deliveryRepository, never()).save(any(WebhookDelivery.class));
    }

    @Test
    void retryRejectsBlankIds() {
        assertThrows(BusinessException.class, () -> service.retryDelivery(" ", "s1", "d1"));
        assertThrows(BusinessException.class, () -> service.retryDelivery("tenant-1", " ", "d1"));
        assertThrows(BusinessException.class, () -> service.retryDelivery("tenant-1", "s1", " "));
    }

    @Test
    void healthAggregatesCountsAndOldestDueAge() {
        when(deliveryRepository.countByTenantIdAndStatus("tenant-1", DeliveryStatus.PENDING))
                .thenReturn(3L);
        when(deliveryRepository.countByTenantIdAndStatus("tenant-1", DeliveryStatus.SUCCEEDED))
                .thenReturn(7L);
        when(deliveryRepository.countByTenantIdAndStatus("tenant-1", DeliveryStatus.FAILED))
                .thenReturn(1L);
        when(deliveryRepository.countDue("tenant-1", DeliveryStatus.PENDING, NOW)).thenReturn(2L);
        when(deliveryRepository.oldestDueCreatedAt("tenant-1", DeliveryStatus.PENDING, NOW))
                .thenReturn(NOW.minusSeconds(3600));

        WebhookDeliveryHealth health = service.health("tenant-1");

        assertEquals(new WebhookDeliveryHealth(3, 2, 7, 1, NOW.minusSeconds(3600)), health);
    }

    @Test
    void healthRejectsBlankTenant() {
        assertThrows(BusinessException.class, () -> service.health(" "));
    }
}
