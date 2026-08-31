package com.example.saferoute;

import android.content.Context;
import org.osmdroid.util.GeoPoint;
import java.util.List;

public interface SafetyDataProvider {
    SafetyScorer.SafetyScoreResult getRouteSafety(Context context, SafetyScorer.RouteMetadata meta, List<GeoPoint> safeHavenPoints, List<CommunityReport> liveReports, boolean offline);
}
