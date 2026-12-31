package com.busbooking.dto.payment;

import jakarta.validation.constraints.Size;

/**
 * Optional client hints for payment initiation.
 *
 * <p>Authoritative amount and currency are ALWAYS computed on the server from
 * {@code bookings.total_amount_inr} and {@code INR}; any client-supplied amount,
 * currency, or booking identifier is ignored.</p>
 */
public record InitiatePaymentRequest(
        @Size(max = 32, message = "paymentMethodHint must not exceed 32 characters")
        String paymentMethodHint
) {}
