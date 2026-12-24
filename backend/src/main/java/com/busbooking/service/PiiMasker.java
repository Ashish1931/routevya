package com.busbooking.service;

/**
 * Masks passenger contact details for unauthenticated booking-draft retrieval responses.
 */
public final class PiiMasker {

    private PiiMasker() {}

    public static String maskEmail(String email) {
        if (email == null) {
            return "***";
        }
        String trimmed = email.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0 || atIndex == trimmed.length() - 1) {
            return "***";
        }
        return trimmed.charAt(0) + "***" + trimmed.substring(atIndex);
    }

    public static String maskPhone(String phone) {
        if (phone == null) {
            return "******";
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 4) {
            return "******";
        }
        return "******" + digits.substring(digits.length() - 4);
    }
}
