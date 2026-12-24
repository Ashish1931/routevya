package com.busbooking.service;

import com.busbooking.dto.BookingDraftResponse;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.exception.ConflictException;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Non-transactional coordinator for booking-draft creation.
 *
 * <p>Delegates each attempt to {@link BookingDraftAttemptService#createDraftAttempt}
 * ({@code REQUIRES_NEW}) and retries up to {@value #MAX_IDENTIFIER_ATTEMPTS} times
 * <strong>only</strong> on collisions involving {@code uk_bookings_display_code} or
 * {@code uk_bookings_access_token_hash}. Seat conflicts, validation errors, foreign-key
 * violations, and unrelated integrity errors fail immediately without retry.</p>
 */
@Service
public class BookingDraftService {

    static final int MAX_IDENTIFIER_ATTEMPTS = 3;
    private static final String UK_DISPLAY_CODE = "uk_bookings_display_code";
    private static final String UK_ACCESS_TOKEN_HASH = "uk_bookings_access_token_hash";
    private static final Logger log = LoggerFactory.getLogger(BookingDraftService.class);

    private final BookingDraftAttemptService attemptService;

    public BookingDraftService(BookingDraftAttemptService attemptService) {
        this.attemptService = attemptService;
    }

    public DraftCreationResult createDraft(CreateBookingDraftRequest request) {
        for (int attempt = 1; attempt <= MAX_IDENTIFIER_ATTEMPTS; attempt++) {
            try {
                return attemptService.createDraftAttempt(request);
            } catch (DataIntegrityViolationException ex) {
                if (!isIdentifierCollision(ex)) {
                    throw ex;
                }
                if (attempt == MAX_IDENTIFIER_ATTEMPTS) {
                    log.warn("Booking identifier collision persisted after {} attempts", MAX_IDENTIFIER_ATTEMPTS);
                    throw new ConflictException(
                            "BOOKING_CONFLICT",
                            "Could not allocate a unique booking reference. Please retry."
                    );
                }
                log.warn("Booking identifier collision on attempt {}; retrying with fresh identifiers", attempt);
            }
        }
        throw new ConflictException(
                "BOOKING_CONFLICT",
                "Could not allocate a unique booking reference. Please retry."
        );
    }

    static boolean isIdentifierCollision(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains(UK_DISPLAY_CODE) || lower.contains(UK_ACCESS_TOKEN_HASH)) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    public record DraftCreationResult(BookingDraftResponse response, String plaintextToken) {}
}
