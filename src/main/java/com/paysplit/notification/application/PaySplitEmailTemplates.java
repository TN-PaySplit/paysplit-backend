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
        String body = "<p style=\"margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#374151;\">"
                + "Enter the 6-digit verification code below in PaySplit to confirm your email address.</p>"
                + otpHighlightCard("Verification Code", safeOtp)
                + "<p style=\"margin:0;font-size:13px;line-height:1.5;color:#6B7280;\">"
                + "This code expires in <strong>"
                + expiresMinutes
                + " minutes</strong>. If you did not create a PaySplit account, you can safely ignore this email.</p>";
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Email Verification",
                "Hi " + safeName + ", confirm your email",
                body);
    }

    public static String passwordReset(String firstName, String otp, int expiresMinutes, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeOtp = escapeHtml(otp);
        String body = "<p style=\"margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#374151;\">"
                + "Hi "
                + safeName
                + ", enter the 6-digit code below in PaySplit to set a new password.</p>"
                + otpHighlightCard("Password Reset Code", safeOtp)
                + "<p style=\"margin:0;font-size:13px;line-height:1.5;color:#6B7280;\">"
                + "This code expires in <strong>"
                + expiresMinutes
                + " minutes</strong>. If you did not request a password reset, you can safely ignore this email.</p>";
        return wrapEmail(
                "#FFF6EC",
                "#B45309",
                "Password Reset",
                "Reset your PaySplit password",
                body);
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
        String body = "<p style=\"margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#374151;\">"
                + "Hi "
                + safeName
                + ", PaySplit processed your salary split (<strong>"
                + safeTrigger
                + "</strong>) across your configured destinations.</p>"
                + kpiSummaryBox("Total Allocated", safeAllocated, "Remaining Salary", safeRemainder)
                + "<p style=\"margin:0;font-size:13px;line-height:1.5;color:#6B7280;\">"
                + "Open Split History in your PaySplit app to view wallet allocations, payouts, and receipts.</p>";
        return wrapEmail(
                "#EBF9EE",
                "#15803D",
                "Salary Split &middot; " + safeStatus,
                "Your salary distribution summary",
                body);
    }

    public static String salaryReminder(
            String firstName, String expectedPayday, String rulesUrl, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safePayday = escapeHtml(expectedPayday);
        String body = "<p style=\"margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#374151;\">"
                + "Hi "
                + safeName
                + ", your expected salary date is approaching.</p>"
                + "<div style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;border-radius:12px;"
                + "padding:16px;margin:0 0 16px 0;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;margin-bottom:4px;\">"
                + "Expected Payday</div>"
                + "<div style=\"font-size:18px;font-weight:700;color:#111827;\">"
                + safePayday
                + "</div></div>"
                + "<p style=\"margin:0;font-size:13px;line-height:1.5;color:#6B7280;\">"
                + "This is a schedule estimate based on your settings. Automated split rules only run "
                + "once an incoming deposit is confirmed. Review your rules anytime in the PaySplit app.</p>";
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Payday Reminder",
                "Your expected payday is coming up",
                body);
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
        String body = "<p style=\"margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#374151;\">"
                + "Hi "
                + safeName
                + ", here is your automated PaySplit distribution summary for <strong>"
                + safeMonth
                + "</strong>.</p>"
                + kpiSummaryBox("Total Distributed", safeTotal, "Completed Runs", String.valueOf(splitCount))
                + "<p style=\"margin:0;font-size:13px;line-height:1.5;color:#6B7280;\">"
                + "Open your PaySplit dashboard anytime to view wallet balances and downloadable receipts.</p>";
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Monthly Summary",
                "Your " + safeMonth + " summary",
                body);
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

    private static String otpHighlightCard(String label, String otp) {
        return "<div style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;border-radius:12px;"
                + "padding:18px;text-align:center;margin:0 0 16px 0;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;"
                + "text-transform:uppercase;letter-spacing:0.06em;margin-bottom:6px;\">"
                + label
                + "</div>"
                + "<div style=\"font-family:Consolas,Menlo,monospace;font-size:30px;font-weight:700;"
                + "letter-spacing:0.2em;color:#0F172A;\">"
                + otp
                + "</div></div>";
    }

    private static String kpiSummaryBox(
            String leftLabel, String leftValue, String rightLabel, String rightValue) {
        return "<div style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;border-radius:12px;"
                + "padding:14px 16px;margin:0 0 16px 0;\">"
                + "<div style=\"margin-bottom:10px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;margin-bottom:2px;\">"
                + leftLabel
                + "</div><div style=\"font-size:18px;font-weight:700;color:#111827;\">"
                + leftValue
                + "</div></div>"
                + "<div style=\"border-top:1px solid #C2E5FC;padding-top:10px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;margin-bottom:2px;\">"
                + rightLabel
                + "</div><div style=\"font-size:18px;font-weight:700;color:#111827;\">"
                + rightValue
                + "</div></div></div>";
    }

    private static String wrapEmail(
            String badgeBg,
            String badgeColor,
            String badgeText,
            String title,
            String bodyHtml) {
        return "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">"
                + "<title>"
                + title
                + "</title></head>"
                + "<body style=\"margin:0;background-color:#F5F7FA;padding:24px 16px;"
                + "font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;"
                + "color:#111827;\">"
                + "<div style=\"max-width:520px;margin:0 auto;background-color:#FFFFFF;"
                + "border:1px solid #EBEBEB;border-radius:16px;overflow:hidden;\">"
                + "<div style=\"background-color:#0F172A;padding:18px 24px;\">"
                + "<span style=\"display:inline-block;width:10px;height:10px;"
                + "background-color:#33A7F5;border-radius:3px;vertical-align:middle;"
                + "margin-right:8px;\"></span>"
                + "<span style=\"font-size:16px;font-weight:700;color:#FFFFFF;vertical-align:middle;"
                + "letter-spacing:-0.02em;\">PaySplit</span></div>"
                + "<div style=\"padding:24px;\">"
                + "<div style=\"margin-bottom:14px;\"><span style=\"display:inline-block;"
                + "background-color:"
                + badgeBg
                + ";color:"
                + badgeColor
                + ";font-size:11px;font-weight:600;padding:4px 10px;border-radius:9999px;\">"
                + badgeText
                + "</span></div>"
                + "<h1 style=\"margin:0 0 12px 0;font-size:20px;line-height:1.3;font-weight:600;"
                + "color:#111827;\">"
                + title
                + "</h1>"
                + bodyHtml
                + "</div>"
                + "<div style=\"background-color:#FBFBFB;border-top:1px solid #EBEBEB;"
                + "padding:14px 24px;font-size:12px;line-height:1.5;color:#6B7280;\">"
                + "PaySplit &mdash; Automated salary splitting. You received this transactional email "
                + "because of activity on your PaySplit account."
                + "</div></div></body></html>";
    }
}
