package com.example.saferoute;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public class PhoneHashUtils {

    /**
     * Normalizes a raw phone number into E.164 standard format.
     * E.g. "(555) 019-2831" -> "+15550192831" (or "+91..." if no country code provided)
     */
    public static String normalizePhoneNumber(String rawPhone) {
        if (rawPhone == null || rawPhone.trim().isEmpty()) return "";
        String cleaned = rawPhone.replaceAll("[^0-9+]", "");
        if (cleaned.startsWith("+")) {
            return cleaned;
        }
        // If 10 digits without leading +, default to +91
        if (cleaned.length() == 10) {
            return "+91" + cleaned;
        } else if (cleaned.length() == 11 && cleaned.startsWith("1")) {
            return "+" + cleaned;
        }
        return "+" + cleaned;
    }

    /**
     * Returns SHA-256 hex string representation of the given text.
     */
    public static String sha256(String text) {
        if (text == null || text.isEmpty()) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
