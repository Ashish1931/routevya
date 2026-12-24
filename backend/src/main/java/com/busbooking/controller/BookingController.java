package com.busbooking.controller;

import com.busbooking.dto.BookingDraftResponse;
import com.busbooking.dto.CreateBookingDraftRequest;
import com.busbooking.service.BookingDraftService;
import com.busbooking.service.BookingDraftService.DraftCreationResult;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {

    public static final String BOOKING_TOKEN_HEADER = "X-Booking-Token";

    private final BookingDraftService bookingDraftService;

    public BookingController(BookingDraftService bookingDraftService) {
        this.bookingDraftService = bookingDraftService;
    }

    @PostMapping("/drafts")
    public ResponseEntity<BookingDraftResponse> createDraft(
            @Valid @RequestBody CreateBookingDraftRequest request
    ) {
        DraftCreationResult result = bookingDraftService.createDraft(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .header(BOOKING_TOKEN_HEADER, result.plaintextToken())
                .body(result.response());
    }
}
