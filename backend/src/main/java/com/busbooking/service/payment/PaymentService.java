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
import com.busbooking.service.payment.PaymentProviderAdapter.ProviderOrderResult;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Non-transactional coordinator for payment initiation and read-only status lookup.
 * Calls the external {@link PaymentProviderAdapter} strictly <strong>outside</strong>
 * database locks and transactions.
 */
@Service
public class PaymentService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final BookingTokenService tokenService;
    private final PaymentInitiationTxService initiationTxService;
    private final List<PaymentProviderAdapter> adapters;
    private final AppProperties appProperties;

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

        // 1. Short REQUIRES_NEW lock-first tx persists INITIATED + stable payment_ref (or replays).
        PreparedInitiation prepared = initiationTxService.prepareOrReplay(
                bookingRef.scheduleId(),
                bookingRef.bookingId(),
                adapter.providerCode(),
                normalizedKey,
                fingerprint
        );

        String notice = adapter.isSimulated() ? SimulatedSandboxPaymentProvider.SIMULATED_NOTICE : null;
        if (prepared.replayed()) {
            String checkoutSession = null;
            if (prepared.status() == PaymentStatus.PENDING || prepared.status() == PaymentStatus.INITIATED) {
                if (prepared.providerOrderId() != null) {
                    checkoutSession = "REPLAY:" + prepared.providerOrderId();
                }
            }
            PaymentInitiationResponse response = new PaymentInitiationResponse(
                    prepared.paymentRef(),
                    prepared.bookingDisplayCode(),
                    prepared.provider(),
                    prepared.providerOrderId(),
                    prepared.status(),
                    prepared.amountInr(),
                    prepared.currency(),
                    checkoutSession,
                    prepared.bookingExpiresAtUtc(),
                    prepared.isSample(),
                    adapter.isSimulated(),
                    notice
            );
            return new PaymentInitiationResult(response, true);
        }

        // 2. Call provider adapter strictly OUTSIDE DB transactions and locks.
        ProviderOrderResult orderResult;
        try {
            orderResult = adapter.createPaymentOrder(new PaymentOrderCommand(
                    prepared.paymentRef(),
                    prepared.amountPaise(),
                    prepared.currency(),
                    methodHint
            ));
        } catch (RuntimeException ex) {
            initiationTxService.markOrderCreationFailed(prepared.paymentId(), "PROVIDER_ORDER_FAILED");
            throw new ConflictException("PAYMENT_PROVIDER_ERROR", "Could not initiate payment with provider. Please retry.");
        }

        Payment pending = initiationTxService.markPending(prepared.paymentId(), orderResult.providerOrderId());
        PaymentInitiationResponse response = new PaymentInitiationResponse(
                pending.getPaymentRef(),
                prepared.bookingDisplayCode(),
                pending.getProvider(),
                pending.getProviderOrderId(),
                pending.getStatus(),
                pending.getAmountInr(),
                pending.getCurrency(),
                orderResult.checkoutSessionToken(),
                prepared.bookingExpiresAtUtc(),
                pending.isSample(),
                adapter.isSimulated(),
                orderResult.notice()
        );
        return new PaymentInitiationResult(response, false);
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

    public record PaymentInitiationResult(PaymentInitiationResponse response, boolean replayed) {}
}
