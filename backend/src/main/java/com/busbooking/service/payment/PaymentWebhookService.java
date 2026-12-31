package com.busbooking.service.payment;

import com.busbooking.config.PaymentProperties;
import com.busbooking.controller.PaymentWebhookController;
import com.busbooking.entity.enums.PaymentEventProcessingStatus;
import com.busbooking.exception.PayloadTooLargeException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.exception.UnauthorizedException;
import com.busbooking.service.payment.BookingConfirmationService.ConfirmationResult;
import com.busbooking.service.payment.PaymentEventReceiptService.ReceiptResult;
import com.busbooking.service.payment.PaymentProviderAdapter.VerifiedWebhookEvent;
import com.busbooking.service.payment.PaymentScheduleLookupService.LookupResult;
import com.busbooking.service.payment.PaymentScheduleLookupService.Outcome;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Non-transactional coordinator enforcing the ADR's exact three-transaction flow:
 * <ol>
 *   <li>Verify HMAC signature &amp; timestamp against raw bytes (no DB access).</li>
 *   <li>Event Receipt ({@link PaymentEventReceiptService}) — commits {@code RECEIVED}
 *       with normalized correlation fields and {@code payment_id = NULL}.</li>
 *   <li>Stage A ({@link PaymentScheduleLookupService}) — resolves immutable {@code schedule_id}
 *       in a closed read-only transaction.</li>
 *   <li>Stage B ({@link BookingConfirmationService}) — {@code REQUIRES_NEW}, locks
 *       {@code bus_schedules} FIRST, revalidates, and commits atomically.</li>
 * </ol>
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);
    private static final Duration INVALID_LOG_INTERVAL = Duration.ofMinutes(1);

    private final List<PaymentProviderAdapter> adapters;
    private final PaymentEventReceiptService receiptService;
    private final PaymentScheduleLookupService scheduleLookupService;
    private final BookingConfirmationService confirmationService;
    private final PaymentProperties paymentProperties;
    private final Clock clock;

    private Instant invalidLogWindowStart;
    private long invalidSuppressedCount;

    public PaymentWebhookService(
            List<PaymentProviderAdapter> adapters,
            PaymentEventReceiptService receiptService,
            PaymentScheduleLookupService scheduleLookupService,
            BookingConfirmationService confirmationService,
            PaymentProperties paymentProperties,
            Clock clock
    ) {
        this.adapters = adapters;
        this.receiptService = receiptService;
        this.scheduleLookupService = scheduleLookupService;
        this.confirmationService = confirmationService;
        this.paymentProperties = paymentProperties;
        this.clock = clock;
    }

    public ConfirmationResult handleWebhook(String providerPath, byte[] rawBody, Map<String, String> headers) {
        // Defense-in-depth size guard BEFORE provider lookup, HMAC, JSON parsing, or DB persistence.
        if (rawBody != null && rawBody.length > paymentProperties.maxWebhookBodyBytes()) {
            logInvalidWebhookIfDue("Rejected oversized payment webhook payload");
            throw new PayloadTooLargeException(
                    PaymentWebhookController.PAYLOAD_TOO_LARGE_CODE,
                    PaymentWebhookController.PAYLOAD_TOO_LARGE_MESSAGE
            );
        }

        PaymentProviderAdapter adapter = findAdapter(providerPath)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_PROVIDER_NOT_FOUND", "Payment provider not found."));

        // 1. Verify signature & replay timestamp BEFORE any DB access.
        VerifiedWebhookEvent verifiedEvent;
        try {
            verifiedEvent = adapter.verifyAndParseWebhook(rawBody, headers);
        } catch (UnauthorizedException ex) {
            logInvalidWebhookIfDue();
            throw ex;
        }

        String payloadSha256 = PaymentCryptoAndMoney.sha256Hex(rawBody);

        // 2. Event Receipt (independent REQUIRES_NEW tx, payment_id = NULL).
        ReceiptResult receipt;
        try {
            receipt = receiptService.insertReceivedEvent(verifiedEvent, payloadSha256);
        } catch (DataIntegrityViolationException ex) {
            receipt = receiptService.findExistingReceipt(verifiedEvent.provider(), verifiedEvent.providerEventId());
        }

        if (receipt.duplicate() && !digestsEqual(receipt.payloadSha256(), payloadSha256)) {
            // Conditional atomic UPDATE ensures only RECEIVED can become FAILED_NEEDS_REVIEW;
            // PROCESSED and IGNORED terminal audit states are never downgraded.
            receiptService.markNeedsReview(receipt.eventId());
            logInvalidWebhookIfDue("Duplicate webhook event ID received with conflicting payload digest");
            return ConfirmationResult.NEEDS_REVIEW;
        }

        if (receipt.status() == PaymentEventProcessingStatus.PROCESSED
                || receipt.status() == PaymentEventProcessingStatus.IGNORED) {
            return ConfirmationResult.NOOP_ALREADY_PROCESSED;
        }
        if (receipt.status() == PaymentEventProcessingStatus.FAILED_NEEDS_REVIEW) {
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 3. Stage A (separate closed read-only tx resolving payment & immutable schedule_id).
        LookupResult lookup = scheduleLookupService.resolveForEvent(receipt.eventId());
        if (lookup.outcome() != Outcome.RESOLVED) {
            receiptService.markNeedsReview(receipt.eventId());
            return ConfirmationResult.NEEDS_REVIEW;
        }

        // 4. Stage B (separate REQUIRES_NEW bean acquiring bus_schedules lock FIRST).
        return confirmationService.processVerifiedEvent(
                receipt.eventId(),
                lookup.scheduleId(),
                lookup.paymentId(),
                verifiedEvent
        );
    }

    private Optional<PaymentProviderAdapter> findAdapter(String providerPath) {
        if (providerPath == null || providerPath.isBlank()) {
            return Optional.empty();
        }
        return adapters.stream()
                .filter(adapter -> adapter.providerCode().equalsIgnoreCase(providerPath.trim()))
                .findFirst();
    }

    private static boolean digestsEqual(String storedDigest, String incomingDigest) {
        if (storedDigest == null || incomingDigest == null) {
            return false;
        }
        byte[] stored = storedDigest.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] incoming = incomingDigest.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(stored, incoming);
    }

    private void logInvalidWebhookIfDue() {
        logInvalidWebhookIfDue("Rejected invalid payment webhook");
    }

    private synchronized void logInvalidWebhookIfDue(String reason) {
        Instant now = clock.instant();
        if (invalidLogWindowStart == null || !now.isBefore(invalidLogWindowStart.plus(INVALID_LOG_INTERVAL))) {
            if (invalidSuppressedCount > 0) {
                log.warn("{} suppressedSinceLastLog={}", reason, invalidSuppressedCount);
            } else {
                log.warn("{}", reason);
            }
            invalidLogWindowStart = now;
            invalidSuppressedCount = 0L;
        } else {
            invalidSuppressedCount++;
        }
    }
}
