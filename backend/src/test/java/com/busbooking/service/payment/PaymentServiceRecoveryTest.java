package com.busbooking.service.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.busbooking.config.AppProperties;
import com.busbooking.dto.payment.InitiatePaymentRequest;
import com.busbooking.dto.payment.PaymentInitiationResponse;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Payment;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.exception.ConflictException;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.service.BookingTokenService;
import com.busbooking.service.payment.PaymentInitiationTxService.PreparedInitiation;
import com.busbooking.service.payment.PaymentProviderAdapter.PaymentOrderCommand;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderOrderRejectedException;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderOrderResult;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderPaymentSnapshot;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import com.busbooking.service.payment.PaymentService.PaymentInitiationResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentServiceRecoveryTest {

    private static final Instant EXPIRES = Instant.parse("2027-01-10T10:15:00Z");
    private static final String TOKEN = "valid-opaque-token";
    private static final String TOKEN_HASH = "a".repeat(64);
    private static final String PAYMENT_REF = "PAY-RECOVERY00000001";
    private static final String ORDER_ID = "SIM_ORD_" + PAYMENT_REF;
    private static final String SESSION_TOKEN = "SIM_SES_REAL_TOKEN_12345";

    private BookingRepository bookingRepository;
    private PaymentRepository paymentRepository;
    private BookingTokenService tokenService;
    private PaymentInitiationTxService initiationTxService;
    private AppProperties appProperties;

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        tokenService = mock(BookingTokenService.class);
        initiationTxService = mock(PaymentInitiationTxService.class);
        appProperties = new AppProperties("Routevya", "SAMPLE", null);

        BusSchedule schedule = mock(BusSchedule.class);
        when(schedule.getId()).thenReturn(10L);

        Booking booking = mock(Booking.class);
        when(booking.getId()).thenReturn(20L);
        when(booking.getSchedule()).thenReturn(schedule);
        when(booking.getAccessTokenHash()).thenReturn(TOKEN_HASH);
        when(booking.getDisplayCode()).thenReturn("RV-REC-001");

        when(tokenService.isValidAccessTokenFormat(TOKEN)).thenReturn(true);
        when(tokenService.sha256Hex(TOKEN)).thenReturn(TOKEN_HASH);
        when(tokenService.hashesEqual(TOKEN_HASH, TOKEN_HASH)).thenReturn(true);
        when(bookingRepository.findDetailedByAccessTokenHash(TOKEN_HASH)).thenReturn(Optional.of(booking));
    }

    @Test
    void concurrentIdenticalRequestsReturnInProgressWithoutDuplicateProviderCalls() throws Exception {
        CountDownLatch insideProvider = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);
        AtomicInteger createCalls = new AtomicInteger();

        StubAdapter adapter = new StubAdapter() {
            @Override
            public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
                createCalls.incrementAndGet();
                insideProvider.countDown();
                try {
                    assertThat(releaseProvider.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                ProviderOrderResult created = new ProviderOrderResult(ORDER_ID, SESSION_TOKEN, SimulatedSandboxPaymentProvider.SIMULATED_NOTICE);
                orders.put(command.paymentRef(), created);
                return created;
            }
        };

        PreparedInitiation fresh = prepared(PaymentStatus.INITIATED, null, true, false);
        PreparedInitiation initiatedReplay = prepared(PaymentStatus.INITIATED, null, true, true);
        Payment pending = pendingPayment(PaymentStatus.PENDING, ORDER_ID);

        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-conc", fingerprint("UPI")))
                .thenReturn(fresh);
        when(initiationTxService.findExistingByKey(20L, "idem-conc", fingerprint("UPI")))
                .thenReturn(Optional.of(initiatedReplay));
        when(initiationTxService.markPending(30L, ORDER_ID)).thenReturn(pending);

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<PaymentInitiationResult> first = pool.submit(() ->
                    service.initiatePayment(TOKEN, "idem-conc", new InitiatePaymentRequest("UPI")));
            assertThat(insideProvider.await(5, TimeUnit.SECONDS)).isTrue();

            // Concurrent identical request sees IN_PROGRESS and does NOT call adapter or fabricate a session.
            PaymentInitiationResult second = service.initiatePayment(TOKEN, "idem-conc", new InitiatePaymentRequest("UPI"));
            assertThat(second.inProgress()).isTrue();
            assertThat(second.response().checkoutSession()).isNull();
            assertThat(second.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_IN_PROGRESS);
            assertThat(second.response().providerOrderId()).isNull();

            // Different fingerprint while first is still in flight still throws 409 conflict.
            when(initiationTxService.findExistingByKey(20L, "idem-conc", fingerprint("CARD")))
                    .thenThrow(new ConflictException("IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST", "conflict"));
            assertThatThrownBy(() -> service.initiatePayment(TOKEN, "idem-conc", new InitiatePaymentRequest("CARD")))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("code", "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST");

            releaseProvider.countDown();
            PaymentInitiationResult firstRes = first.get(5, TimeUnit.SECONDS);
            assertThat(firstRes.inProgress()).isFalse();
            assertThat(firstRes.replayed()).isFalse();
            assertThat(firstRes.response().checkoutSession()).isEqualTo(SESSION_TOKEN);
            assertThat(firstRes.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_READY);
            assertThat(createCalls.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void recoversAfterOrderCreatedBeforeMarkPendingWithoutCallingCreateAgain() {
        AtomicInteger createCalls = new AtomicInteger();
        StubAdapter adapter = new StubAdapter() {
            @Override
            public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
                createCalls.incrementAndGet();
                throw new AssertionError("Should recover existing order without calling createPaymentOrder");
            }
        };
        adapter.orders.put(PAYMENT_REF, new ProviderOrderResult(ORDER_ID, SESSION_TOKEN, SimulatedSandboxPaymentProvider.SIMULATED_NOTICE));

        Payment pending = pendingPayment(PaymentStatus.PENDING, ORDER_ID);
        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-rec", fingerprint("UPI")))
                .thenReturn(prepared(PaymentStatus.INITIATED, null, true, true));
        when(initiationTxService.markPending(30L, ORDER_ID)).thenReturn(pending);

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        PaymentInitiationResult res = service.initiatePayment(TOKEN, "idem-rec", new InitiatePaymentRequest("UPI"));
        assertThat(res.replayed()).isTrue();
        assertThat(res.response().status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(res.response().providerOrderId()).isEqualTo(ORDER_ID);
        assertThat(res.response().checkoutSession()).isEqualTo(SESSION_TOKEN);
        assertThat(res.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_READY);
        assertThat(createCalls.get()).isZero();
        verify(initiationTxService).markPending(30L, ORDER_ID);
    }

    @Test
    void ambiguousFailureKeepsPaymentInitiatedAndAllowsSafeRetryRecovery() {
        AtomicInteger attempts = new AtomicInteger();
        StubAdapter adapter = new StubAdapter() {
            @Override
            public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
                if (attempts.incrementAndGet() == 1) {
                    throw new RuntimeException("Simulated read timeout");
                }
                ProviderOrderResult created = new ProviderOrderResult(ORDER_ID, SESSION_TOKEN, SimulatedSandboxPaymentProvider.SIMULATED_NOTICE);
                orders.put(command.paymentRef(), created);
                return created;
            }
        };

        Payment pending = pendingPayment(PaymentStatus.PENDING, ORDER_ID);
        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-amb", fingerprint("UPI")))
                .thenReturn(prepared(PaymentStatus.INITIATED, null, true, false))
                .thenReturn(prepared(PaymentStatus.INITIATED, null, true, true));
        when(initiationTxService.markPending(30L, ORDER_ID)).thenReturn(pending);

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        // First call times out -> MUST keep INITIATED (NOT mark FAILED).
        assertThatThrownBy(() -> service.initiatePayment(TOKEN, "idem-amb", new InitiatePaymentRequest("UPI")))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "PAYMENT_PROVIDER_ERROR");
        verify(initiationTxService).markOrderCreationAmbiguous(30L, PaymentService.REASON_ORDER_RECOVERY_PENDING);
        verify(initiationTxService, never()).markOrderCreationFailed(anyLong(), anyString());

        // Retry with same Idempotency-Key completes using same paymentRef.
        PaymentInitiationResult recovered = service.initiatePayment(TOKEN, "idem-amb", new InitiatePaymentRequest("UPI"));
        assertThat(recovered.replayed()).isTrue();
        assertThat(recovered.response().paymentRef()).isEqualTo(PAYMENT_REF);
        assertThat(recovered.response().checkoutSession()).isEqualTo(SESSION_TOKEN);
        assertThat(recovered.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_READY);
    }

    @Test
    void definiteProviderRejectionMarksPaymentFailed() {
        StubAdapter adapter = new StubAdapter() {
            @Override
            public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
                throw new ProviderOrderRejectedException("Currency unsupported");
            }
        };
        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-rej", fingerprint("UPI")))
                .thenReturn(prepared(PaymentStatus.INITIATED, null, true, false));

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        assertThatThrownBy(() -> service.initiatePayment(TOKEN, "idem-rej", new InitiatePaymentRequest("UPI")))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "PAYMENT_PROVIDER_ERROR");
        verify(initiationTxService).markOrderCreationFailed(30L, PaymentService.REASON_ORDER_REJECTED);
        verify(initiationTxService, never()).markOrderCreationAmbiguous(anyLong(), anyString());
    }

    @Test
    void pendingReplayWithoutRecoverableSessionNeverFabricatesFakeToken() {
        StubAdapter adapter = new StubAdapter(); // orders map empty — provider cannot recover session token
        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-lost", fingerprint("UPI")))
                .thenReturn(prepared(PaymentStatus.PENDING, ORDER_ID, true, true));

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        PaymentInitiationResult res = service.initiatePayment(TOKEN, "idem-lost", new InitiatePaymentRequest("UPI"));
        assertThat(res.replayed()).isTrue();
        assertThat(res.response().providerOrderId()).isEqualTo(ORDER_ID);
        assertThat(res.response().checkoutSession()).isNull();
        assertThat(res.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_RECOVERY_REQUIRED);
    }

    @Test
    void ineligiblePendingReplaySuppressesCheckoutSessionAndNeverCallsProvider() {
        StubAdapter adapter = new StubAdapter();
        adapter.orders.put(PAYMENT_REF, new ProviderOrderResult(ORDER_ID, SESSION_TOKEN, SimulatedSandboxPaymentProvider.SIMULATED_NOTICE));

        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-inelig", fingerprint("UPI")))
                .thenReturn(prepared(PaymentStatus.PENDING, ORDER_ID, false, true));

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        PaymentInitiationResult res = service.initiatePayment(TOKEN, "idem-inelig", new InitiatePaymentRequest("UPI"));
        assertThat(res.replayed()).isTrue();
        assertThat(res.response().status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(res.response().providerOrderId()).isEqualTo(ORDER_ID);
        assertThat(res.response().checkoutSession()).isNull();
        assertThat(res.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_NOT_APPLICABLE);
    }

    @Test
    void prePersistenceConcurrentInitiationReturnsRetryable409WithoutFabricatingPaymentRef() throws Exception {
        CountDownLatch insidePrepare = new CountDownLatch(1);
        CountDownLatch releasePrepare = new CountDownLatch(1);
        StubAdapter adapter = new StubAdapter();

        when(initiationTxService.prepareOrReplay(10L, 20L, "SIMULATED", "idem-pre", fingerprint("UPI")))
                .thenAnswer(invocation -> {
                    insidePrepare.countDown();
                    assertThat(releasePrepare.await(5, TimeUnit.SECONDS)).isTrue();
                    return prepared(PaymentStatus.INITIATED, null, true, false);
                });
        // Row is not persisted yet while Thread 1 is paused inside prepareOrReplay.
        when(initiationTxService.findExistingByKey(20L, "idem-pre", fingerprint("UPI")))
                .thenReturn(Optional.empty());
        Payment pending = pendingPayment(PaymentStatus.PENDING, ORDER_ID);
        when(initiationTxService.markPending(30L, ORDER_ID)).thenReturn(pending);

        PaymentService service = new PaymentService(
                bookingRepository, paymentRepository, tokenService, initiationTxService, List.of(adapter), appProperties
        );

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<PaymentInitiationResult> first = pool.submit(() ->
                    service.initiatePayment(TOKEN, "idem-pre", new InitiatePaymentRequest("UPI")));
            assertThat(insidePrepare.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> service.initiatePayment(TOKEN, "idem-pre", new InitiatePaymentRequest("UPI")))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("code", "PAYMENT_INITIATION_IN_PROGRESS");
            assertThat(adapter.orders).isEmpty();

            releasePrepare.countDown();
            PaymentInitiationResult res = first.get(5, TimeUnit.SECONDS);
            assertThat(res.response().paymentRef()).isEqualTo(PAYMENT_REF);
            assertThat(res.response().checkoutSession()).isEqualTo(SESSION_TOKEN);
            assertThat(res.response().checkoutSessionStatus()).isEqualTo(PaymentInitiationResponse.SESSION_READY);
            assertThat(adapter.orders).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private static String fingerprint(String methodHint) {
        return PaymentCryptoAndMoney.sha256Hex("SIMULATED|" + methodHint);
    }

    private static PreparedInitiation prepared(
            PaymentStatus status,
            String providerOrderId,
            boolean bookingEligible,
            boolean replayed
    ) {
        return new PreparedInitiation(
                30L, PAYMENT_REF, "RV-REC-001", "SIMULATED", providerOrderId,
                new BigDecimal("699.00"), 69_900L, "INR", status, EXPIRES, true, bookingEligible, replayed
        );
    }

    private static Payment pendingPayment(PaymentStatus status, String providerOrderId) {
        Payment payment = mock(Payment.class);
        when(payment.getProviderOrderId()).thenReturn(providerOrderId);
        when(payment.getStatus()).thenReturn(status);
        return payment;
    }

    private static class StubAdapter implements PaymentProviderAdapter {
        final ConcurrentHashMap<String, ProviderOrderResult> orders = new ConcurrentHashMap<>();

        @Override
        public String providerCode() {
            return "SIMULATED";
        }

        @Override
        public boolean isSimulated() {
            return true;
        }

        @Override
        public ProviderOrderResult createPaymentOrder(PaymentOrderCommand command) {
            return orders.computeIfAbsent(command.paymentRef(), ref ->
                    new ProviderOrderResult(ORDER_ID, SESSION_TOKEN, SimulatedSandboxPaymentProvider.SIMULATED_NOTICE));
        }

        @Override
        public Optional<ProviderOrderResult> findPaymentOrderByRef(String paymentRef) {
            return Optional.ofNullable(orders.get(paymentRef));
        }

        @Override
        public ProviderPaymentSnapshot fetchPaymentStatus(String paymentRef, String providerOrderId) {
            return null;
        }

        @Override
        public VerifiedWebhookEvent verifyAndParseWebhook(byte[] rawBody, Map<String, String> headers) {
            throw new UnsupportedOperationException();
        }
    }
}
