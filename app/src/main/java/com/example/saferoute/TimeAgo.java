package com.example.saferoute;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * TimeAgo utility class to return clean, concise relative timestamps (e.g. "2m", "1h", "Yesterday", "Aug 9").
 */
public class TimeAgo {
    public static String format(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;
        if (diff < 0) return "just now";

        long minutes = diff / 60000;
        if (minutes < 1) return "just now";
        if (minutes < 60) return minutes + "m";

        long hours = minutes / 60;
        if (hours < 24) return hours + "h";

        // Check if yesterday
        Calendar today = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(timestamp);

        if (today.get(Calendar.YEAR) == target.get(Calendar.YEAR)) {
            int dayDiff = today.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR);
            if (dayDiff == 1) {
                return "Yesterday";
            }
        }

        SimpleDateFormat sdf = new SimpleDateFormat("MMM d", Locale.US);
        return sdf.format(new Date(timestamp));
    }
}
