package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.busbooking.dto.BookingDraftResponse;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.dto.PassengerSeatRequest;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.PassengerGender;
import com.busbooking.exception.ConflictException;
import com.busbooking.service.BookingDraftService.DraftCreationResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class BookingDraftCollisionRetryTest {

    private final CreateBookingDraftRequest sampleRequest = new CreateBookingDraftRequest(
            1L,
            "rider@example.com",
            "+919000000000",
            List.of(new PassengerSeatRequest(10L, "Rider", 28, PassengerGender.MALE))
    );

    @Test
    void retriesOnDisplayCodeCollisionAndReturnsOnlyWinningToken() {
        BookingDraftAttemptService attemptService = mock(BookingDraftAttemptService.class);
        DraftCreationResult success = result("RV-D-WIN001", "winning-token-after-display-collision");

        when(attemptService.createDraftAttempt(sampleRequest))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'bookings.uk_bookings_display_code'"))
                .thenReturn(success);

        BookingDraftService service = new BookingDraftService(attemptService);
        DraftCreationResult actual = service.createDraft(sampleRequest);

        assertThat(actual.plaintextToken()).isEqualTo("winning-token-after-display-collision");
        assertThat(actual.response().displayCode()).isEqualTo("RV-D-WIN001");
        verify(attemptService, times(2)).createDraftAttempt(sampleRequest);
    }

    @Test
    void retriesOnTokenHashCollisionAndReturnsOnlyWinningToken() {
        BookingDraftAttemptService attemptService = mock(BookingDraftAttemptService.class);
        DraftCreationResult success = result("RV-D-WIN002", "winning-token-after-hash-collision");

        when(attemptService.createDraftAttempt(sampleRequest))
                .thenThrow(new DataIntegrityViolationException(
                        "constraint violation",
                        new RuntimeException("UNIQUE index violation: uk_bookings_access_token_hash")
                ))
                .thenReturn(success);

        BookingDraftService service = new BookingDraftService(attemptService);
        DraftCreationResult actual = service.createDraft(sampleRequest);

        assertThat(actual.plaintextToken()).isEqualTo("winning-token-after-hash-collision");
        verify(attemptService, times(2)).createDraftAttempt(sampleRequest);
    }

    @Test
    void throwsControlledConflictAfterThreeConsecutiveIdentifierCollisions() {
        BookingDraftAttemptService attemptService = mock(BookingDraftAttemptService.class);

        when(attemptService.createDraftAttempt(sampleRequest))
                .thenThrow(new DataIntegrityViolationException("uk_bookings_display_code"))
                .thenThrow(new DataIntegrityViolationException("uk_bookings_access_token_hash"))
                .thenThrow(new DataIntegrityViolationException("uk_bookings_display_code"));

        BookingDraftService service = new BookingDraftService(attemptService);

        assertThatThrownBy(() -> service.createDraft(sampleRequest))
                .isInstanceOf(ConflictException.class)
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("BOOKING_CONFLICT"));
        verify(attemptService, times(3)).createDraftAttempt(sampleRequest);
    }

    @Test
    void doesNotRetryOnSeatConflictOrUnrelatedDatabaseIntegrityFailures() {
        BookingDraftAttemptService seatAttemptService = mock(BookingDraftAttemptService.class);
        when(seatAttemptService.createDraftAttempt(sampleRequest))
                .thenThrow(new ConflictException("SEAT_ALREADY_UNAVAILABLE", "Seat L1 is already held or booked."));

        assertThatThrownBy(() -> new BookingDraftService(seatAttemptService).createDraft(sampleRequest))
                .isInstanceOf(ConflictException.class)
                .satisfies(ex -> assertThat(((ConflictException) ex).getCode()).isEqualTo("SEAT_ALREADY_UNAVAILABLE"));
        verify(seatAttemptService, times(1)).createDraftAttempt(sampleRequest);

        BookingDraftAttemptService fkAttemptService = mock(BookingDraftAttemptService.class);
        when(fkAttemptService.createDraftAttempt(sampleRequest))
                .thenThrow(new DataIntegrityViolationException("uk_bseats_active_seat violation"));

        assertThatThrownBy(() -> new BookingDraftService(fkAttemptService).createDraft(sampleRequest))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(fkAttemptService, times(1)).createDraftAttempt(sampleRequest);
    }

    private static DraftCreationResult result(String displayCode, String token) {
        Instant now = Instant.parse("2027-01-05T19:00:00Z");
        BookingDraftResponse response = new BookingDraftResponse(
                displayCode, BookingStatus.DRAFT, "SAMPLE", true, 1L,
                LocalDate.of(2027, 1, 10), "Asia/Kolkata", now, now,
                new BigDecimal("699.00"), now, now.plusSeconds(900), 900L,
                List.of(), true, "draft"
        );
        return new DraftCreationResult(response, token);
    }
}
