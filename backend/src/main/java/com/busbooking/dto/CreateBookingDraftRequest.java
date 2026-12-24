package com.busbooking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Request body for creating a time-limited booking draft (15-minute seat hold).
 * Client-supplied fare fields are intentionally absent: fares are always computed server-side.
 */
public record CreateBookingDraftRequest(
        @NotNull(message = "scheduleId is required.")
        @Positive(message = "scheduleId must be a positive integer.")
        Long scheduleId,

        @NotBlank(message = "contactEmail is required.")
        @Email(message = "contactEmail must be a valid email address.")
        @Size(max = 160, message = "contactEmail must be at most 160 characters.")
        String contactEmail,

        @NotBlank(message = "contactPhone is required.")
        @Pattern(regexp = "^\\+?[0-9\\s-]{7,20}$", message = "contactPhone must be a valid phone number.")
        @Size(max = 32, message = "contactPhone must be at most 32 characters.")
        String contactPhone,

        @NotEmpty(message = "At least one passenger seat selection is required.")
        @Size(min = 1, max = 6, message = "A booking draft may include between 1 and 6 seats.")
        List<@NotNull(message = "Passenger entry must not be null.") @Valid PassengerSeatRequest> passengers
) {}
