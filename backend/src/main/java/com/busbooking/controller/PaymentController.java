package com.busbooking.controller;

import com.busbooking.dto.payment.InitiatePaymentRequest;
import com.busbooking.dto.payment.PaymentInitiationResponse;
import com.busbooking.dto.payment.PaymentStatusResponse;
import com.busbooking.service.payment.PaymentService;
import com.busbooking.service.payment.PaymentService.PaymentInitiationResult;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/bookings/current/payments")
public class PaymentController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public ResponseEntity<PaymentInitiationResponse> initiatePayment(
            @RequestHeader(value = BookingController.BOOKING_TOKEN_HEADER, required = true) String bookingToken,
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = true) String idempotencyKey,
            @Valid @RequestBody(required = false) InitiatePaymentRequest request
    ) {
        PaymentInitiationResult result = paymentService.initiatePayment(bookingToken, idempotencyKey, request);
        HttpStatus status;
        if (result.inProgress()) {
            status = HttpStatus.ACCEPTED;
        } else if (result.replayed()) {
            status = HttpStatus.OK;
        } else {
            status = HttpStatus.CREATED;
        }
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(result.response());
    }

    @GetMapping
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(
            @RequestHeader(value = BookingController.BOOKING_TOKEN_HEADER, required = true) String bookingToken
    ) {
        PaymentStatusResponse response = paymentService.getPaymentStatus(bookingToken);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}
