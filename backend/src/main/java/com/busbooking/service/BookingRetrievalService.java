package com.busbooking.service;

import com.busbooking.config.AppProperties;
import com.busbooking.config.TimeConfig;
import com.busbooking.dto.BookingDraftDetailsResponse;
import com.busbooking.dto.BookingDraftDetailsSeatDto;
import com.busbooking.entity.Booking;
import com.busbooking.entity.BookingSeat;
import com.busbooking.entity.Bus;
import com.busbooking.entity.BusSchedule;
import com.busbooking.entity.Seat;
import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.exception.BadRequestException;
import com.busbooking.exception.ConflictException;
import com.busbooking.exception.GoneException;
import com.busbooking.exception.ResourceNotFoundException;
import com.busbooking.repository.BookingRepository;
import com.busbooking.repository.BookingSeatRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only service for retrieving an active booking draft via its opaque
 * {@code X-Booking-Token} header. Never mutates booking or seat-allocation state,
 * never logs tokens/hashes, and never returns internal IDs or unmasked contact PII.
 */
@Service
@Transactional(readOnly = true)
public class BookingRetrievalService {

    static final String RETRIEVAL_NOTE =
            "Booking draft only. Not confirmed and no payment processed.";

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final BookingTokenService tokenService;
    private final AppProperties appProperties;
    private final Clock clock;

    public BookingRetrievalService(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            BookingTokenService tokenService,
            AppProperties appProperties,
            Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.tokenService = tokenService;
        this.appProperties = appProperties;
        this.clock = clock;
    }

    public BookingDraftDetailsResponse getCurrentDraft(String plaintextToken) {
        if (plaintextToken == null || plaintextToken.isBlank()) {
            throw new BadRequestException("MISSING_BOOKING_TOKEN", "X-Booking-Token header is required.");
        }
        String trimmedToken = plaintextToken.trim();
        if (!tokenService.isValidAccessTokenFormat(trimmedToken)) {
            throw new BadRequestException("INVALID_BOOKING_TOKEN", "X-Booking-Token header format is invalid.");
        }

        String tokenHash = tokenService.sha256Hex(trimmedToken);
        Booking booking = bookingRepository.findDetailedByAccessTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found."));

        // Constant-time verification against stored SHA-256 hash.
        if (!tokenService.hashesEqual(booking.getAccessTokenHash(), tokenHash)) {
            throw new ResourceNotFoundException("BOOKING_NOT_FOUND", "Booking not found.");
        }

        Instant nowUtc = clock.instant();
        BookingStatus status = booking.getStatus();

        if (status == BookingStatus.EXPIRED
                || (status == BookingStatus.DRAFT && !booking.getExpiresAtUtc().isAfter(nowUtc))) {
            throw new GoneException("BOOKING_DRAFT_EXPIRED", "This booking draft has expired.");
        }
        if (status == BookingStatus.CANCELLED) {
            throw new ConflictException("BOOKING_CANCELLED", "This booking has been cancelled.");
        }
        if (status != BookingStatus.DRAFT) {
            throw new ConflictException("BOOKING_NOT_DRAFT", "This booking is no longer an active draft.");
        }

        List<BookingSeat> allocations = bookingSeatRepository.findDetailedByBookingId(booking.getId());
        List<BookingDraftDetailsSeatDto> seatDtos = allocations.stream()
                .map(allocation -> {
                    Seat seat = allocation.getSeat();
                    return new BookingDraftDetailsSeatDto(
                            seat.getSeatCode(),
                            seat.getDeck(),
                            seat.getSeatType(),
                            allocation.getAllocationStatus(),
                            allocation.getPassenger().getFullName(),
                            allocation.getSeatFareInr()
                    );
                })
                .toList();

        BusSchedule schedule = booking.getSchedule();
        Bus bus = schedule.getBus();
        boolean isSample = booking.isSample()
                || schedule.isSample()
                || bus.isSample()
                || bus.getOperator().isSample()
                || schedule.getRoute().isSample();

        long holdDurationSeconds = Duration.between(booking.getCreatedAtUtc(), booking.getExpiresAtUtc()).toSeconds();
        String dataMode = appProperties.dataMode() != null && !appProperties.dataMode().isBlank()
                ? appProperties.dataMode()
                : "SAMPLE";

        return new BookingDraftDetailsResponse(
                booking.getDisplayCode(),
                status,
                dataMode,
                isSample,
                schedule.getServiceDate(),
                TimeConfig.TRAVEL_ZONE.getId(),
                schedule.getDepartureAtUtc(),
                schedule.getArrivalAtUtc(),
                booking.getCreatedAtUtc(),
                booking.getExpiresAtUtc(),
                holdDurationSeconds,
                booking.getTotalAmountInr(),
                PiiMasker.maskEmail(booking.getContactEmail()),
                PiiMasker.maskPhone(booking.getContactPhone()),
                seatDtos,
                true,
                RETRIEVAL_NOTE
        );
    }
}
