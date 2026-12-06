package com.paysplit.notification.application;

/**
 * Email-client-safe PaySplit-branded HTML templates used both as local/Resend fallback bodies
 * and consistent visual companions to Brevo dynamic templates.
 */
public final class PaySplitEmailTemplates {

    private static final String DEFAULT_APP_URL = "https://my-paysplit.vercel.app";

    private PaySplitEmailTemplates() {}

    public static String normalizeAppUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return DEFAULT_APP_URL;
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? DEFAULT_APP_URL : trimmed;
    }

    public static String emailVerification(String firstName, String otp, int expiresMinutes, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeOtp = escapeHtml(otp);
        String body = "<p style=\"margin:0 0 12px;\">Welcome to PaySplit, "
                + safeName
                + "!</p>"
                + "<p style=\"margin:0 0 16px;color:#374151;\">Your 6-digit verification code is:</p>"
                + otpParagraph(safeOtp)
                + "<p style=\"margin:0;font-size:13px;color:#6B7280;\">This code expires in "
                + expiresMinutes
                + " minutes.</p>";
        return wrapEmail(body);
    }

    public static String passwordReset(String firstName, String otp, int expiresMinutes, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeOtp = escapeHtml(otp);
        String body = "<p style=\"margin:0 0 12px;\">Hi "
                + safeName
                + ",</p>"
                + "<p style=\"margin:0 0 16px;color:#374151;\">"
                + "Your 6-digit PaySplit password reset code is:</p>"
                + otpParagraph(safeOtp)
                + "<p style=\"margin:0;font-size:13px;color:#6B7280;\">This code expires in "
                + expiresMinutes
                + " minutes. Ignore this email if you did not request a reset.</p>";
        return wrapEmail(body);
    }

    public static String splitSummary(
            String firstName,
            String statusLabel,
            String triggerType,
            String allocatedAmount,
            String remainderAmount,
            String historyUrl,
            String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeStatus = escapeHtml(statusLabel);
        String safeTrigger = escapeHtml(triggerType);
        String safeAllocated = escapeHtml(allocatedAmount);
        String safeRemainder = escapeHtml(remainderAmount);
        String body = "<p style=\"margin:0 0 12px;\">Hi "
                + safeName
                + ",</p>"
                + "<p style=\"margin:0 0 16px;color:#374151;\">Your salary split ("
                + safeTrigger
                + ") is <strong>"
                + safeStatus
                + "</strong>.</p>"
                + metricsParagraph("Total allocated", safeAllocated, "Remaining salary", safeRemainder)
                + "<p style=\"margin:0;font-size:13px;color:#6B7280;\">"
                + "Open Split History in PaySplit to view full receipts and payouts.</p>";
        return wrapEmail(body);
    }

    public static String salaryReminder(
            String firstName, String expectedPayday, String rulesUrl, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safePayday = escapeHtml(expectedPayday);
        String body = "<p style=\"margin:0 0 12px;\">Hi "
                + safeName
                + ",</p>"
                + "<p style=\"margin:0 0 16px;color:#374151;\">"
                + "Your expected salary date is coming up:</p>"
                + "<p style=\"margin:0 0 16px;font-size:20px;font-weight:700;color:#1F6493;\">"
                + safePayday
                + "</p>"
                + "<p style=\"margin:0;font-size:13px;color:#6B7280;\">"
                + "This is a schedule estimate. Automated splits only run once an incoming "
                + "deposit is confirmed.</p>";
        return wrapEmail(body);
    }

    public static String monthlySummary(
            String firstName,
            String monthLabel,
            long splitCount,
            String totalAllocated,
            String dashboardUrl,
            String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeMonth = escapeHtml(monthLabel);
        String safeTotal = escapeHtml(totalAllocated);
        String body = "<p style=\"margin:0 0 12px;\">Hi "
                + safeName
                + ",</p>"
                + "<p style=\"margin:0 0 16px;color:#374151;\">"
                + "Here is your PaySplit distribution summary for <strong>"
                + safeMonth
                + "</strong>:</p>"
                + metricsParagraph(
                        "Total distributed", safeTotal, "Completed runs", String.valueOf(splitCount))
                + "<p style=\"margin:0;font-size:13px;color:#6B7280;\">"
                + "Open your PaySplit dashboard anytime to review wallet balances and receipts.</p>";
        return wrapEmail(body);
    }

    static String escapeHtml(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String safeDisplayName(String firstName) {
        return (firstName == null || firstName.isBlank()) ? "there" : firstName.trim();
    }

    private static String otpParagraph(String otp) {
        return "<p style=\"margin:0 0 16px;font-size:26px;font-weight:700;"
                + "letter-spacing:4px;color:#1F6493;\">"
                + otp
                + "</p>";
    }

    private static String metricsParagraph(
            String leftLabel, String leftValue, String rightLabel, String rightValue) {
        return "<p style=\"margin:0 0 16px;padding:12px 14px;background-color:#F8FAFC;"
                + "border-left:3px solid #33A7F5;\">"
                + leftLabel
                + ": <strong style=\"color:#1F6493;\">"
                + leftValue
                + "</strong><br>"
                + rightLabel
                + ": <strong>"
                + rightValue
                + "</strong></p>";
    }

    private static String wrapEmail(String bodyHtml) {
        return "<div style=\"font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Arial,"
                + "sans-serif;max-width:480px;color:#111827;font-size:15px;line-height:1.6;\">"
                + "<p style=\"margin:0 0 16px;font-size:16px;font-weight:700;color:#0F172A;"
                + "border-bottom:2px solid #33A7F5;padding-bottom:8px;\">PaySplit</p>"
                + bodyHtml
                + "</div>";
    }
}
