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
        String verifyUrl = escapeHtml(normalizeAppUrl(appUrl) + "/verify-email");
        String body = "<p style=\"margin:0 0 18px 0;font-size:14px;line-height:1.6;color:#414141;\">"
                + "Use the 6-digit verification code below to confirm your email address and unlock "
                + "KYC verification and salary account setup.</p>"
                + otpHighlightCard("Verification Code", safeOtp)
                + "<p style=\"margin:0 0 8px 0;font-size:13px;line-height:1.5;color:#5F5F5F;\">"
                + "This code expires in <strong style=\"color:#000000;\">"
                + expiresMinutes
                + " minutes</strong>. Never share this code with anyone.</p>"
                + ctaButton("Verify Email", verifyUrl);
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Email Verification",
                "Welcome to PaySplit, " + safeName + "!",
                body,
                appUrl);
    }

    public static String passwordReset(String firstName, String otp, int expiresMinutes, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safeOtp = escapeHtml(otp);
        String resetUrl = escapeHtml(normalizeAppUrl(appUrl) + "/reset-password");
        String body = "<p style=\"margin:0 0 18px 0;font-size:14px;line-height:1.6;color:#414141;\">"
                + "Hi "
                + safeName
                + ", we received a request to reset your PaySplit password. Enter the 6-digit code "
                + "below to choose a new password.</p>"
                + otpHighlightCard("Password Reset Code", safeOtp)
                + "<p style=\"margin:0 0 8px 0;font-size:13px;line-height:1.5;color:#5F5F5F;\">"
                + "Expires in <strong style=\"color:#000000;\">"
                + expiresMinutes
                + " minutes</strong>. If you didn&apos;t request this reset, you can safely ignore this email.</p>"
                + ctaButton("Reset Password", resetUrl);
        return wrapEmail(
                "#FFF6EC",
                "#B45309",
                "Security Notice",
                "Reset your password",
                body,
                appUrl);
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
        String safeHistory = escapeHtml(historyUrl);
        String body = "<p style=\"margin:0 0 18px 0;font-size:14px;line-height:1.6;color:#414141;\">"
                + "Hi "
                + safeName
                + ", PaySplit processed your salary split (<strong style=\"color:#000000;\">"
                + safeTrigger
                + "</strong>) across your configured destinations.</p>"
                + twoColumnKpi(
                        "Total Allocated", safeAllocated, "Remaining Salary", safeRemainder)
                + "<p style=\"margin:0 0 8px 0;font-size:13px;line-height:1.5;color:#5F5F5F;\">"
                + "Inspect individual wallet allocations, external payouts, and double-entry ledger "
                + "receipts anytime in Split History.</p>"
                + ctaButton("View Split History", safeHistory);
        return wrapEmail(
                "#EBF9EE",
                "#15803D",
                "Salary Split &bull; " + safeStatus,
                "Your salary distribution summary",
                body,
                appUrl);
    }

    public static String salaryReminder(
            String firstName, String expectedPayday, String rulesUrl, String appUrl) {
        String safeName = escapeHtml(safeDisplayName(firstName));
        String safePayday = escapeHtml(expectedPayday);
        String safeRules = escapeHtml(rulesUrl);
        String body = "<p style=\"margin:0 0 18px 0;font-size:14px;line-height:1.6;color:#414141;\">"
                + "Hi "
                + safeName
                + ", your expected salary date is right around the corner.</p>"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\" style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;"
                + "border-radius:14px;margin:0 0 18px 0;\"><tr><td style=\"padding:16px 18px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;margin-bottom:4px;\">"
                + "Expected Payday</div>"
                + "<div style=\"font-size:20px;font-weight:700;color:#000000;"
                + "font-variant-numeric:tabular-nums;\">"
                + safePayday
                + "</div></td></tr></table>"
                + "<p style=\"margin:0 0 8px 0;font-size:13px;line-height:1.6;color:#5F5F5F;\">"
                + "<strong style=\"color:#000000;\">Note:</strong> Your expected payday is a schedule "
                + "estimate based on your preferences — automated split rules only execute once an "
                + "incoming salary deposit is confirmed.</p>"
                + ctaButton("Review Split Rules", safeRules);
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Payday Reminder",
                "Your expected payday is coming up",
                body,
                appUrl);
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
        String safeDashboard = escapeHtml(dashboardUrl);
        String body = "<p style=\"margin:0 0 18px 0;font-size:14px;line-height:1.6;color:#414141;\">"
                + "Hi "
                + safeName
                + ", here is a summary of your automated PaySplit salary distributions for "
                + "<strong style=\"color:#000000;\">"
                + safeMonth
                + "</strong>.</p>"
                + twoColumnKpi(
                        "Total Distributed", safeTotal, "Completed Runs", String.valueOf(splitCount))
                + "<p style=\"margin:0 0 8px 0;font-size:13px;line-height:1.5;color:#5F5F5F;\">"
                + "Open your dashboard to inspect wallet balances, downloadable receipts, and "
                + "cash-flow breakdowns.</p>"
                + ctaButton("Open Dashboard", safeDashboard);
        return wrapEmail(
                "#EBF6FE",
                "#1F6493",
                "Monthly Digest",
                "Your " + safeMonth + " Summary",
                body,
                appUrl);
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
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\" style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;"
                + "border-radius:14px;margin:0 0 18px 0;\"><tr><td align=\"center\" "
                + "style=\"padding:20px 16px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;"
                + "text-transform:uppercase;letter-spacing:0.08em;margin-bottom:6px;\">"
                + label
                + "</div>"
                + "<div style=\"font-family:'SFMono-Regular',Consolas,'Liberation Mono',Menlo,"
                + "monospace;font-size:32px;font-weight:700;letter-spacing:0.22em;color:#0F172A;"
                + "font-variant-numeric:tabular-nums;\">"
                + otp
                + "</div></td></tr></table>";
    }

    private static String twoColumnKpi(
            String leftLabel, String leftValue, String rightLabel, String rightValue) {
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\" style=\"margin:0 0 18px 0;\"><tr>"
                + "<td width=\"49%\" style=\"background-color:#EBF6FE;border:1px solid #C2E5FC;"
                + "border-radius:14px;padding:16px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#1F6493;margin-bottom:4px;\">"
                + leftLabel
                + "</div><div style=\"font-size:20px;font-weight:700;color:#000000;"
                + "font-variant-numeric:tabular-nums;\">"
                + leftValue
                + "</div></td><td width=\"2%\"></td>"
                + "<td width=\"49%\" style=\"background-color:#FBFBFB;border:1px solid #EBEBEB;"
                + "border-radius:14px;padding:16px;\">"
                + "<div style=\"font-size:11px;font-weight:600;color:#5F5F5F;margin-bottom:4px;\">"
                + rightLabel
                + "</div><div style=\"font-size:20px;font-weight:700;color:#000000;"
                + "font-variant-numeric:tabular-nums;\">"
                + rightValue
                + "</div></td></tr></table>";
    }

    private static String ctaButton(String label, String href) {
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "style=\"margin:24px 0 6px 0;\"><tr><td style=\"background-color:#33A7F5;"
                + "border-radius:12px;\"><a href=\""
                + href
                + "\" style=\"display:inline-block;padding:12px 22px;font-size:14px;font-weight:600;"
                + "color:#FFFFFF;text-decoration:none;\">"
                + label
                + "</a></td></tr></table>";
    }

    private static String wrapEmail(
            String badgeBg,
            String badgeColor,
            String badgeText,
            String title,
            String bodyHtml,
            String appUrl) {
        String safeAppUrl = escapeHtml(normalizeAppUrl(appUrl));
        return "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\" />"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />"
                + "<title>"
                + title
                + "</title></head>"
                + "<body style=\"margin:0;padding:0;background-color:#F5F7FA;font-family:'Inter',"
                + "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;"
                + "color:#111827;-webkit-font-smoothing:antialiased;\">"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\" style=\"background-color:#F5F7FA;padding:32px 16px;\">"
                + "<tr><td align=\"center\">"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\" style=\"max-width:560px;background-color:#FFFFFF;"
                + "border:1px solid #EBEBEB;border-radius:20px;overflow:hidden;\">"
                + "<tr><td style=\"background-color:#0F172A;padding:22px 28px;\">"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "width=\"100%\"><tr><td style=\"vertical-align:middle;\">"
                + "<span style=\"display:inline-block;width:12px;height:12px;"
                + "background-color:#33A7F5;border-radius:3px;vertical-align:middle;"
                + "margin-right:8px;\"></span>"
                + "<span style=\"font-size:18px;font-weight:700;letter-spacing:-0.02em;"
                + "color:#FFFFFF;vertical-align:middle;\">PaySplit</span>"
                + "</td><td align=\"right\" style=\"vertical-align:middle;\">"
                + "<span style=\"font-size:11px;font-weight:500;color:#94A3B8;\">"
                + "Automated Salary Distribution</span></td></tr></table></td></tr>"
                + "<tr><td style=\"padding:28px;\">"
                + "<div style=\"margin-bottom:16px;\"><span style=\"display:inline-block;"
                + "background-color:"
                + badgeBg
                + ";color:"
                + badgeColor
                + ";font-size:11px;font-weight:600;padding:5px 12px;border-radius:9999px;\">"
                + badgeText
                + "</span></div>"
                + "<h1 style=\"margin:0 0 12px 0;font-size:22px;line-height:1.3;font-weight:600;"
                + "color:#000000;letter-spacing:-0.02em;\">"
                + title
                + "</h1>"
                + bodyHtml
                + "</td></tr>"
                + "<tr><td style=\"background-color:#FBFBFB;border-top:1px solid #EBEBEB;"
                + "padding:18px 28px;\"><p style=\"margin:0 0 6px 0;font-size:12px;line-height:1.5;"
                + "color:#5F5F5F;\">Need help? Open <a href=\""
                + safeAppUrl
                + "\" style=\"color:#1F6493;text-decoration:underline;\">PaySplit</a> or review "
                + "your account settings.</p>"
                + "<p style=\"margin:0;font-size:11px;line-height:1.5;color:#7C7C7C;\">"
                + "PaySplit &bull; Deterministic Salary Splits &bull; Automated Security Notice"
                + "</p></td></tr></table></td></tr></table></body></html>";
    }
}
