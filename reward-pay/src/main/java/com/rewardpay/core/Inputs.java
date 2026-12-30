package com.rewardpay.core;

import java.util.Locale;
import java.util.regex.Pattern;

/** User input ko saaf aur validate karta hai. Pure Java, koi framework nahi. */
public final class Inputs {
    private static final Pattern MOBILE = Pattern.compile("[6-9]\\d{9}");
    private static final Pattern UPI = Pattern.compile("[A-Za-z0-9._-]{2,80}@[A-Za-z][A-Za-z0-9]{1,30}");
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}][\\p{L}\\p{M} .'-]{1,79}");

    private Inputs() {
    }

    public static String mobile(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("[\\s()+-]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!MOBILE.matcher(digits).matches()) {
            throw BusinessException.invalid("Enter a valid 10-digit mobile number.");
        }
        return digits;
    }

    public static String code(String raw) {
        String code = raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z0-9]{" + Secrets.CODE_LENGTH + "}")) {
            throw BusinessException.invalid("Enter the full " + Secrets.CODE_LENGTH + "-character reward code.");
        }
        return code;
    }

    public static String upi(String raw) {
        String upi = raw == null ? "" : raw.trim();
        if (!UPI.matcher(upi).matches()) {
            throw BusinessException.invalid("Enter a valid UPI ID, for example name@bank.");
        }
        return upi.toLowerCase(Locale.ROOT);
    }

    public static String name(String raw) {
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (!NAME.matcher(name).matches()) {
            throw BusinessException.invalid("Enter your name as it appears in your bank account.");
        }
        return name;
    }

    public static String text(String raw, String label, int max) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty() || text.length() > max) {
            throw BusinessException.invalid(label + " is required (up to " + max + " characters).");
        }
        return text;
    }

    public static String maskUpi(String upi) {
        int at = upi.indexOf('@');
        return upi.substring(0, Math.min(2, at)) + "****" + upi.substring(at);
    }
}
