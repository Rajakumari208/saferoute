package com.example.saferoute;

/**
 * Centralized place for all API keys, URLs, and constant values.
 * This makes it easy to update keys without searching through the entire codebase.
 */
public class Constants {
    
    // MapTiler Configuration
    // Sign up for free at maptiler.com to get your key.
    // The format is: https://api.maptiler.com/maps/streets-v2/256/{z}/{x}/{y}.png?key=YOUR_KEY
    public static final String MAPTILER_API_KEY = BuildConfig.MAPTILER_API_KEY;
    public static final String MAPTILER_TILE_URL = "https://api.maptiler.com/maps/streets-v2/256/";
    
    // SafeRoute Backend Configuration
    public static final String BACKEND_BASE_URL = BuildConfig.BACKEND_BASE_URL;
    public static final String BACKEND_COMPARE_URL = BACKEND_BASE_URL + "/routes/compare";
    public static final String HEATMAP_URL = BACKEND_BASE_URL + "/heatmap";

    // OSRM Routing Configuration (Free public demo server)
    public static final String OSRM_ROUTE_URL_DRIVING = "https://router.project-osrm.org/route/v1/driving/";
    public static final String OSRM_ROUTE_URL_WALKING = "https://router.project-osrm.org/route/v1/foot/";
    public static final String OSRM_FOOT_URL = "https://router.project-osrm.org/route/v1/foot/";
    public static final String OSRM_ROUTE_URL = OSRM_ROUTE_URL_DRIVING;
    
    // Overpass API Configuration (OpenStreetMap query engine for nearby POIs)
    public static final String OVERPASS_API_URL = "https://overpass-api.de/api/interpreter";
    
    // Feature Request Codes
    public static final int REQ_CODE_LOCATION = 101;
    public static final int REQ_CODE_SMS = 102;
    public static final int REQ_CODE_VOICE = 103;
    public static final int REQ_CODE_VOICE_SEARCH = 104;
    public static final int REQ_CODE_NOTIFICATIONS = 105;

    // SOS Configuration
    public static final String SOS_TRIGGER_PHRASE = "help me";
    public static final float SHAKE_THRESHOLD = 15.0f; 

    // Safety Scoring Weights
    public static final int WEIGHT_REPORT_INCIDENT = -30;
    public static final int WEIGHT_REPORT_SAFE = 15;
    public static final int WEIGHT_SAFE_HAVEN = 10;

    // SharedPreferences Keys
    public static final String PREF_NAME = "SafeRoutePrefs";
    public static final String KEY_STREAK = "safestRouteStreak";
    public static final String KEY_HIGH_CONTRAST = "highContrastEnabled";
    public static final String KEY_SHAKE_SOS = "shake_sos_enabled";
    public static final String KEY_VOICE_SOS = "voice_sos_enabled";
    public static final String KEY_COMMUNITY_ALERTS = "community_alerts_enabled";
}
