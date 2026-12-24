package com.busbooking.dto;

import com.busbooking.entity.enums.PassengerGender;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PassengerSeatRequest(
        @NotNull(message = "seatId is required.")
        @Positive(message = "seatId must be a positive integer.")
        Long seatId,

        @NotBlank(message = "fullName is required.")
        @Size(max = 120, message = "fullName must be at most 120 characters.")
        String fullName,

        @NotNull(message = "age is required.")
        @Min(value = 1, message = "age must be between 1 and 120.")
        @Max(value = 120, message = "age must be between 1 and 120.")
        Integer age,

        @NotNull(message = "gender is required.")
        PassengerGender gender
) {}
