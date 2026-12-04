package com.paysplit.common.security;

public final class MaskingUtils {

    private MaskingUtils() {}

    /**
     * Masks sensitive identifiers such as BVN, NIN, or bank account numbers,
     * preserving only the last 4 characters when available.
     */
    public static String maskIdentifier(String raw) {
        if (raw == null || raw.isBlank()) {
            return "****";
        }
        String trimmed = raw.trim();
        if (trimmed.length() <= 4) {
            return "*".repeat(trimmed.length());
        }
        return "*".repeat(trimmed.length() - 4) + trimmed.substring(trimmed.length() - 4);
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "****";
        }
        int atIdx = email.indexOf('@');
        if (atIdx <= 1) {
            return "***" + (atIdx >= 0 ? email.substring(atIdx) : "");
        }
        return email.charAt(0) + "***" + email.substring(atIdx - 1);
    }
}
