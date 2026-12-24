package com.busbooking.repository.projection;

/**
 * Minimal identifier projection for candidate expired booking drafts so the
 * expiry sweep never loads contact details, tokens, or token hashes.
 */
public record ExpiredDraftRef(Long bookingId, Long scheduleId) {}
