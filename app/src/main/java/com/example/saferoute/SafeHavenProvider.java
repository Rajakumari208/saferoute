package com.example.saferoute;

import org.osmdroid.util.GeoPoint;
import java.util.List;

public interface SafeHavenProvider {
    interface SafeHavenCallback {
        void onSuccess(List<SafetyScorer.SafeHavenPoint> points);
        void onFailure(Throwable t);
    }
    void queryNearbySafeHavens(GeoPoint center, double radiusMeters, SafeHavenCallback callback);
}
