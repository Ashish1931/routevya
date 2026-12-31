package com.busbooking.service.payment;

import com.busbooking.config.AppProperties;
import com.busbooking.dto.payment.InitiatePaymentRequest;
import com.busbooking.dto.payment.PaymentInitiationResponse;
import com.busbooking.dto.payment.PaymentStatusResponse;
import com.busbooking.dto.payment.PaymentSummaryDto;
import com.busbooking.entity.Booking;
import com.busbooking.entity.Payment;
import com.busbooking.entity.enums.PaymentStatus;
import com.busbooking.exception.BadRequestException;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.PaymentRepository;
import com.busbooking.service.BookingTokenService;
import com.busbooking.service.payment.PaymentInitiationTxService.PreparedInitiation;
import com.busbooking.service.payment.PaymentProviderAdapter.PaymentOrderCommand;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderOrderRejectedException;
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderOrderResult;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Non-transactional coordinator for payment initiation and read-only status lookup.
 * Calls the external {@link PaymentProviderAdapter} strictly <strong>outside</strong>
 * database locks and transactions.
 *
 * <p>Uses a single-JVM in-flight guard keyed by {@code (bookingId, idempotencyKey)} to
 * avoid redundant concurrent provider order calls within one instance. Cross-instance
 * safety remains enforced by the schedule lock, unique database constraints, and
 * provider-side idempotency on {@code paymentRef}.</p>
 */
@Service
public class PaymentService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;
    static final String REASON_ORDER_REJECTED = "PROVIDER_ORDER_REJECTED";
    static final String REASON_ORDER_RECOVERY_PENDING = "PROVIDER_ORDER_RECOVERY_PENDING";

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final BookingTokenService tokenService;
    private final PaymentInitiationTxService initiationTxService;
    private final List<PaymentProviderAdapter> adapters;
    private final AppProperties appProperties;
    private final ConcurrentHashMap<String, Boolean> inFlightByBookingAndKey = new ConcurrentHashMap<>();

    public PaymentService(
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            BookingTokenService tokenService,
            PaymentInitiationTxService initiationTxService,
            List<PaymentProviderAdapter> adapters,
            AppProperties appProperties
    ) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.tokenService = tokenService;
        this.initiationTxService = initiationTxService;
        this.adapters = adapters;
        this.appProperties = appProperties;
    }

    public PaymentInitiationResult initiatePayment(
            String bookingToken,
            String idempotencyKey,
            InitiatePaymentRequest request
    ) {
        BookingTokenRef bookingRef = resolveBookingByToken(bookingToken);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        PaymentProviderAdapter adapter = requireActiveAdapter();

        String methodHint = (request != null && request.paymentMethodHint() != null && !request.paymentMethodHint().isBlank())
                ? request.paymentMethodHint().trim().toUpperCase(Locale.ROOT)
                : "";
        String fingerprint = PaymentCryptoAndMoney.sha256Hex(adapter.providerCode() + "|" + methodHint);
        String notice = adapter.isSimulated() ? SimulatedSandboxPaymentProvider.SIMULATED_NOTICE : null;
        String flightKey = bookingRef.bookingId() + "|" + normalizedKey;

        // Avoid duplicate concurrent provider calls for the same (booking, idempotencyKey) in this JVM.
        if (inFlightByBookingAndKey.putIfAbsent(flightKey, Boolean.TRUE) != null) {
            return handleConcurrentRetry(bookingRef.bookingId(), normalizedKey, fingerprint, adapter, notice);
        }

        try {
            // 1. Short REQUIRES_NEW lock-first tx persists INITIATED + stable payment_ref (or replays).
            PreparedInitiation prepared = initiationTxService.prepareOrReplay(
                    bookingRef.scheduleId(),
                    bookingRef.bookingId(),
                    adapter.providerCode(),
                    normalizedKey,
                    fingerprint
            );

            if (prepared.replayed()) {
                return handleReplay(prepared, adapter, methodHint, notice);
            }

            // 2. Call provider adapter strictly OUTSIDE DB transactions and locks.
            return createOrderAndMarkPending(prepared, adapter, methodHint, notice, false);
        } finally {
            inFlightByBookingAndKey.remove(flightKey);
        }
    }

    private PaymentInitiationResult handleConcurrentRetry(
            Long bookingId,
            String normalizedKey,
            String fingerprint,
            PaymentProviderAdapter adapter,
            String notice
    ) {
        Optional<PreparedInitiation> existingOpt = initiationTxService.findExistingByKey(
                bookingId, normalizedKey, fingerprint
        );
        if (existingOpt.isEmpty()) {
            throw new ConflictException(
                    "PAYMENT_INITIATION_IN_PROGRESS",
                    "A payment initiation with this Idempotency-Key is currently in progress. Please retry."
            );
        }
        PreparedInitiation existing = existingOpt.get();
        if (existing.status() == PaymentStatus.INITIATED) {
            return buildResult(existing, existing.providerOrderId(), existing.status(), null,
                    PaymentInitiationResponse.SESSION_IN_PROGRESS, adapter.isSimulated(), notice, true, true);
        }
        if (existing.status() == PaymentStatus.PENDING) {
            if (!existing.bookingEligible()) {
                return buildResult(existing, existing.providerOrderId(), existing.status(), null,
                        PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
            }
            return recoverPendingReplay(existing, adapter, notice);
        }
        return buildResult(existing, existing.providerOrderId(), existing.status(), null,
                PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
    }

    private PaymentInitiationResult handleReplay(
            PreparedInitiation prepared,
            PaymentProviderAdapter adapter,
            String methodHint,
            String notice
    ) {
        if (prepared.status() == PaymentStatus.PENDING) {
            if (!prepared.bookingEligible()) {
                // Suppress session re-exposure for ineligible bookings/schedules/holds without
                // claiming to revoke any session token already delivered to the client earlier.
                return buildResult(prepared, prepared.providerOrderId(), prepared.status(), null,
                        PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
            }
            return recoverPendingReplay(prepared, adapter, notice);
        }

        if (prepared.status() == PaymentStatus.INITIATED) {
            // Check whether the provider already created an order for this stable paymentRef
            // (e.g., crash/interruption after provider call succeeded but before markPending committed).
            Optional<ProviderOrderResult> existingOrder = adapter.findPaymentOrderByRef(prepared.paymentRef());
            if (existingOrder.isPresent()) {
                ProviderOrderResult found = existingOrder.get();
                Payment updated = initiationTxService.markPending(prepared.paymentId(), found.providerOrderId());
                if (updated.getStatus() == PaymentStatus.PENDING && prepared.bookingEligible()) {
                    return buildResult(prepared, updated.getProviderOrderId(), updated.getStatus(),
                            found.checkoutSessionToken(), PaymentInitiationResponse.SESSION_READY,
                            adapter.isSimulated(), found.notice() != null ? found.notice() : notice, true, false);
                }
                return buildResult(prepared, updated.getProviderOrderId(), updated.getStatus(), null,
                        PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
            }

            // Never create a new remote order when the booking/schedule is no longer eligible.
            if (!prepared.bookingEligible()) {
                return buildResult(prepared, prepared.providerOrderId(), prepared.status(), null,
                        PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
            }

            return createOrderAndMarkPending(prepared, adapter, methodHint, notice, true);
        }

        return buildResult(prepared, prepared.providerOrderId(), prepared.status(), null,
                PaymentInitiationResponse.SESSION_NOT_APPLICABLE, adapter.isSimulated(), notice, true, false);
    }

    private PaymentInitiationResult recoverPendingReplay(
            PreparedInitiation prepared,
            PaymentProviderAdapter adapter,
            String notice
    ) {
        Optional<ProviderOrderResult> recovered = adapter.findPaymentOrderByRef(prepared.paymentRef());
        if (recovered.isPresent()
                && recovered.get().checkoutSessionToken() != null
                && !recovered.get().checkoutSessionToken().isBlank()) {
            ProviderOrderResult order = recovered.get();
            String orderId = prepared.providerOrderId() != null ? prepared.providerOrderId() : order.providerOrderId();
            return buildResult(prepared, orderId, prepared.status(), order.checkoutSessionToken(),
                    PaymentInitiationResponse.SESSION_READY, adapter.isSimulated(),
                    order.notice() != null ? order.notice() : notice, true, false);
        }
        // Never fabricate a checkout session token when the provider cannot recover the original context.
        return buildResult(prepared, prepared.providerOrderId(), prepared.status(), null,
                PaymentInitiationResponse.SESSION_RECOVERY_REQUIRED, adapter.isSimulated(), notice, true, false);
    }

    private PaymentInitiationResult createOrderAndMarkPending(
            PreparedInitiation prepared,
            PaymentProviderAdapter adapter,
            String methodHint,
            String notice,
            boolean replayed
    ) {
        ProviderOrderResult orderResult;
        try {
            orderResult = adapter.createPaymentOrder(new PaymentOrderCommand(
                    prepared.paymentRef(),
                    prepared.amountPaise(),
                    prepared.currency(),
                    methodHint
            ));
        } catch (ProviderOrderRejectedException ex) {
            initiationTxService.markOrderCreationFailed(prepared.paymentId(), REASON_ORDER_REJECTED);
            throw new ConflictException("PAYMENT_PROVIDER_ERROR", "Could not initiate payment with provider. Please retry.");
        } catch (RuntimeException ex) {
            // Ambiguous failure (e.g., timeout): keep INITIATED so retries safely recover using paymentRef.
            initiationTxService.markOrderCreationAmbiguous(prepared.paymentId(), REASON_ORDER_RECOVERY_PENDING);
            throw new ConflictException(
                    "PAYMENT_PROVIDER_ERROR",
                    "Payment initiation status is pending confirmation with the provider. Please retry with the same Idempotency-Key."
            );
        }

        Payment pending = initiationTxService.markPending(prepared.paymentId(), orderResult.providerOrderId());
        String sessionToken = (pending.getStatus() == PaymentStatus.PENDING) ? orderResult.checkoutSessionToken() : null;
        String sessionStatus = (pending.getStatus() == PaymentStatus.PENDING)
                ? (sessionToken != null && !sessionToken.isBlank()
                        ? PaymentInitiationResponse.SESSION_READY
                        : PaymentInitiationResponse.SESSION_RECOVERY_REQUIRED)
                : PaymentInitiationResponse.SESSION_NOT_APPLICABLE;

        return buildResult(prepared, pending.getProviderOrderId(), pending.getStatus(), sessionToken,
                sessionStatus, adapter.isSimulated(),
                orderResult.notice() != null ? orderResult.notice() : notice, replayed, false);
    }

    private static PaymentInitiationResult buildResult(
            PreparedInitiation prepared,
            String providerOrderId,
            PaymentStatus status,
            String checkoutSession,
            String checkoutSessionStatus,
            boolean simulated,
            String notice,
            boolean replayed,
            boolean inProgress
    ) {
        PaymentInitiationResponse response = new PaymentInitiationResponse(
                prepared.paymentRef(),
                prepared.bookingDisplayCode(),
                prepared.provider(),
                providerOrderId,
                status,
                prepared.amountInr(),
                prepared.currency(),
                checkoutSession,
                checkoutSessionStatus,
                prepared.bookingExpiresAtUtc(),
                prepared.isSample(),
                simulated,
                notice
        );
        return new PaymentInitiationResult(response, replayed, inProgress);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getPaymentStatus(String bookingToken) {
        Booking booking = loadVerifiedBooking(bookingToken);
        Optional<Payment> latestOpt = paymentRepository.findFirstByBooking_IdOrderByCreatedAtUtcDescIdDesc(booking.getId());
        PaymentSummaryDto latestDto = latestOpt.map(payment -> new PaymentSummaryDto(
                payment.getPaymentRef(),
                payment.getProvider(),
                payment.getStatus(),
                payment.getAmountInr(),
                payment.getCurrency(),
                payment.getFailureReason(),
                payment.getUpdatedAtUtc(),
                payment.getCapturedAtUtc()
        )).orElse(null);

        boolean simulated = latestOpt
                .map(p -> "SIMULATED".equalsIgnoreCase(p.getProvider()))
                .orElseGet(() -> adapters.stream().anyMatch(PaymentProviderAdapter::isSimulated));
        String notice = simulated ? SimulatedSandboxPaymentProvider.SIMULATED_NOTICE : null;
        String dataMode = appProperties.dataMode() != null && !appProperties.dataMode().isBlank()
                ? appProperties.dataMode()
                : "SAMPLE";

        return new PaymentStatusResponse(
                booking.getDisplayCode(),
                booking.getStatus(),
                dataMode,
                booking.isSample(),
                simulated,
                notice,
                latestDto
        );
    }

    private BookingTokenRef resolveBookingByToken(String bookingToken) {
        Booking booking = loadVerifiedBooking(bookingToken);
        return new BookingTokenRef(booking.getId(), booking.getSchedule().getId());
    }

    private Booking loadVerifiedBooking(String bookingToken) {
        if (bookingToken == null || bookingToken.isBlank()) {
            throw new BadRequestException("MISSING_BOOKING_TOKEN", "X-Booking-Token header is required.");
        }
        String trimmed = bookingToken.trim();
        if (!tokenService.isValidAccessTokenFormat(trimmed)) {
            throw new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found.");
        }
        String hash = tokenService.sha256Hex(trimmed);
        Booking booking = bookingRepository.findDetailedByAccessTokenHash(hash)
                .orElseThrow(() -> new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found."));
        if (!tokenService.hashesEqual(booking.getAccessTokenHash(), hash)) {
            throw new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found.");
        }
        return booking;
    }

    private PaymentProviderAdapter requireActiveAdapter() {
        return adapters.stream()
                .findFirst()
                .orElseThrow(() -> new ConflictException(
                        "PAYMENT_PROVIDER_UNAVAILABLE",
                        "No payment provider is configured for this environment."
                ));
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("MISSING_IDEMPOTENCY_KEY", "Idempotency-Key header is required.");
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not exceed " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters."
            );
        }
        return trimmed;
    }

    private record BookingTokenRef(Long bookingId, Long scheduleId) {}

    public record PaymentInitiationResult(PaymentInitiationResponse response, boolean replayed, boolean inProgress) {}
}
