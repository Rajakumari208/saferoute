package com.example.saferoute;

import java.util.HashMap;
import java.util.Map;

public class EmergencyNumbers {

    public static class LocalNumbers {
        public final String countryName;
        public final String police;
        public final String ambulance;

        public LocalNumbers(String countryName, String police, String ambulance) {
            this.countryName = countryName;
            this.police = police;
            this.ambulance = ambulance;
        }
    }

    private static final Map<String, LocalNumbers> NUMBERS_MAP = new HashMap<>();

    static {
        NUMBERS_MAP.put("US", new LocalNumbers("United States", "911", "911"));
        NUMBERS_MAP.put("CA", new LocalNumbers("Canada", "911", "911"));
        NUMBERS_MAP.put("GB", new LocalNumbers("United Kingdom", "999", "999"));
        NUMBERS_MAP.put("IN", new LocalNumbers("India", "100", "102"));
        NUMBERS_MAP.put("AU", new LocalNumbers("Australia", "000", "000"));
        NUMBERS_MAP.put("NZ", new LocalNumbers("New Zealand", "111", "111"));
        NUMBERS_MAP.put("ZA", new LocalNumbers("South Africa", "10111", "10177"));
        NUMBERS_MAP.put("FR", new LocalNumbers("France", "17", "15"));
        NUMBERS_MAP.put("DE", new LocalNumbers("Germany", "110", "112"));
        NUMBERS_MAP.put("JP", new LocalNumbers("Japan", "110", "119"));
        NUMBERS_MAP.put("SG", new LocalNumbers("Singapore", "999", "995"));
    }

    public static LocalNumbers getNumbersForCountryCode(String countryCode) {
        if (countryCode == null) return getDefaultNumbers();
        String cleanCode = countryCode.trim().toUpperCase();
        LocalNumbers numbers = NUMBERS_MAP.get(cleanCode);
        if (numbers == null) return getDefaultNumbers();
        return numbers;
    }

    private static LocalNumbers getDefaultNumbers() {
        return new LocalNumbers("Global Fallback", "112", "112");
    }
}
