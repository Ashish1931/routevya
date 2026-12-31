package com.busbooking.exception;

/**
 * Thrown when a request body exceeds a configured server-side size limit (HTTP 413).
 */
public class PayloadTooLargeException extends RuntimeException {

    private final String code;

    public PayloadTooLargeException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
