package com.busbooking.exception;

import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final boolean prodProfile;

    @Autowired
    public GlobalExceptionHandler(Environment environment) {
        this.prodProfile = environment != null && environment.acceptsProfiles(Profiles.of("prod"));
    }

    public GlobalExceptionHandler() {
        this.prodProfile = false;
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(BadRequestException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", "Bad Request");
        if (ex.getCode() != null && !ex.getCode().isBlank()) {
            body.put("code", ex.getCode());
        }
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(ResourceNotFoundException ex) {
        return buildCodedError(HttpStatus.NOT_FOUND, "Not Found", ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(GoneException.class)
    public ResponseEntity<Map<String, Object>> handleGone(GoneException ex) {
        return buildCodedError(HttpStatus.GONE, "Gone", ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(ConflictException ex) {
        return buildCodedError(HttpStatus.CONFLICT, "Conflict", ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity conflict during request processing");
        return buildCodedError(
                HttpStatus.CONFLICT,
                "Conflict",
                "BOOKING_CONFLICT",
                "The requested seats or booking could not be reserved due to a conflict."
        );
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> handleLockFailure(PessimisticLockingFailureException ex) {
        log.warn("Lock conflict during concurrent booking request");
        return buildCodedError(
                HttpStatus.CONFLICT,
                "Conflict",
                "BOOKING_CONFLICT",
                "Another request is updating this schedule. Please retry."
        );
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthorized(UnauthorizedException ex) {
        return buildCodedError(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    public ResponseEntity<Map<String, Object>> handlePayloadTooLarge(PayloadTooLargeException ex) {
        return buildCodedError(HttpStatus.valueOf(413), "Payload Too Large", ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, Object>> handleMissingHeader(MissingRequestHeaderException ex) {
        if ("X-Booking-Token".equalsIgnoreCase(ex.getHeaderName())) {
            return buildCodedError(
                    HttpStatus.BAD_REQUEST,
                    "Bad Request",
                    "MISSING_BOOKING_TOKEN",
                    "X-Booking-Token header is required."
            );
        }
        if ("Idempotency-Key".equalsIgnoreCase(ex.getHeaderName())) {
            return buildCodedError(
                    HttpStatus.BAD_REQUEST,
                    "Bad Request",
                    "MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required."
            );
        }
        return buildError(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "Missing required header: " + ex.getHeaderName(),
                null
        );
    }

    private ResponseEntity<Map<String, Object>> buildCodedError(
            HttpStatus status,
            String error,
            String code,
            String message
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", error);
        if (code != null && !code.isBlank()) {
            body.put("code", code);
        }
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParam(MissingServletRequestParameterException ex) {
        return buildError(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "Missing required parameter: " + ex.getParameterName(),
                null
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return buildError(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "Invalid value for parameter: " + ex.getName(),
                null
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> details = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(
                        v -> v.getPropertyPath().toString(),
                        v -> v.getMessage() != null ? v.getMessage() : "Invalid value",
                        (first, second) -> first
                ));
        return buildError(HttpStatus.BAD_REQUEST, "Validation Failed", "Invalid request parameters.", details);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        err -> err.getField(),
                        err -> err.getDefaultMessage() != null ? err.getDefaultMessage() : "Invalid value",
                        (first, second) -> first
                ));

        return buildError(HttpStatus.BAD_REQUEST, "Validation Failed", "Invalid request body.", fieldErrors);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception ex) {
        String errorRef = UUID.randomUUID().toString();
        if (prodProfile) {
            // Avoid logging full exception objects, messages, or stack traces in production
            // because nested JDBC errors can contain bound parameters, token hashes, or PII.
            log.error(
                    "Unhandled server exception [ref={}] type={} rootCauseType={}",
                    errorRef,
                    ex.getClass().getName(),
                    rootCauseTypeName(ex)
            );
        } else {
            log.error("Unhandled server exception [ref={}]", errorRef, ex);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("error", "Internal Server Error");
        body.put("message", "An unexpected error occurred.");
        body.put("errorRef", errorRef);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    private static String rootCauseTypeName(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getClass().getName();
    }

    private ResponseEntity<Map<String, Object>> buildError(
            HttpStatus status,
            String error,
            String message,
            Map<String, String> details
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", error);
        body.put("message", message);
        if (details != null && !details.isEmpty()) {
            body.put("details", details);
        }
        return ResponseEntity.status(status).body(body);
    }
}
