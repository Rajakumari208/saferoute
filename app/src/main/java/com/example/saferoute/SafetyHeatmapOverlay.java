package com.example.saferoute;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;

import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.Projection;
import org.osmdroid.views.overlay.Overlay;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * SafetyHeatmapOverlay: Visualizes safety scores across visible map bounds with a coarse grid.
 * Off by default for performance; user toggles on/off.
 */
public class SafetyHeatmapOverlay extends Overlay {

    private boolean isHeatmapEnabled = false;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final OkHttpClient client = new OkHttpClient();

    private final List<HeatmapCell> cellsToDraw = new ArrayList<>();
    private BoundingBox lastComputedBox = null;
    private boolean isComputing = false;

    private List<GeoPoint> emergencyPois;
    private List<GeoPoint> safePlaces;
    private List<CommunityReport> incidentReports;

    private final Paint paint = new Paint();

    public static class HeatmapCell {
        public double minLat, maxLat, minLng, maxLng;
        public int color;

        public HeatmapCell(double minLat, double maxLat, double minLng, double maxLng, int color) {
            this.minLat = minLat;
            this.maxLat = maxLat;
            this.minLng = minLng;
            this.maxLng = maxLng;
            this.color = color;
        }
    }

    public SafetyHeatmapOverlay() {
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(true);
    }

    public void setEnabled(boolean enabled) {
        this.isHeatmapEnabled = enabled;
        if (!enabled) {
            cellsToDraw.clear();
            lastComputedBox = null;
        }
    }

    public boolean isHeatmapEnabled() {
        return isHeatmapEnabled;
    }

    public void updateDataSources(List<GeoPoint> emergencyPois, List<GeoPoint> safePlaces, List<CommunityReport> incidentReports) {
        this.emergencyPois = emergencyPois;
        this.safePlaces = safePlaces;
        this.incidentReports = incidentReports;
        this.lastComputedBox = null;
    }

    @Override
    public void draw(Canvas canvas, MapView mapView, boolean shadow) {
        if (shadow || !isHeatmapEnabled || mapView == null) {
            return;
        }

        BoundingBox currentBox = mapView.getBoundingBox();
        if (currentBox == null) return;

        // Check if map view bounds changed significantly (> 0.003 deg shift)
        if (lastComputedBox == null || Math.abs(currentBox.getCenterLatitude() - lastComputedBox.getCenterLatitude()) > 0.003 ||
            Math.abs(currentBox.getCenterLongitude() - lastComputedBox.getCenterLongitude()) > 0.003) {
            triggerGridCalculation(currentBox, mapView);
        }

        Projection projection = mapView.getProjection();
        Point pTopLeft = new Point();
        Point pBottomRight = new Point();

        synchronized (cellsToDraw) {
            for (HeatmapCell cell : cellsToDraw) {
                projection.toPixels(new GeoPoint(cell.maxLat, cell.minLng), pTopLeft);
                projection.toPixels(new GeoPoint(cell.minLat, cell.maxLng), pBottomRight);

                RectF rect = new RectF(pTopLeft.x, pTopLeft.y, pBottomRight.x, pBottomRight.y);
                paint.setColor(cell.color);
                canvas.drawRect(rect, paint);
            }
        }
    }

    private BoundingBox lastPendingBox = null;
    private MapView lastPendingMapView = null;

    private final Runnable debounceComputeRunnable = new Runnable() {
        @Override
        public void run() {
            if (lastPendingBox != null && lastPendingMapView != null) {
                triggerGridCalculationInternal(lastPendingBox, lastPendingMapView);
            }
        }
    };

    private void triggerGridCalculation(final BoundingBox bbox, final MapView mapView) {
        if (isComputing) return;
        
        lastPendingBox = bbox;
        lastPendingMapView = mapView;
        
        // Debounce calculation (FIX E)
        mainHandler.removeCallbacks(debounceComputeRunnable);
        mainHandler.postDelayed(debounceComputeRunnable, 600); 
    }

    private void triggerGridCalculationInternal(final BoundingBox bbox, final MapView mapView) {
        if (isComputing) return;
        isComputing = true;

        executor.execute(() -> {
            try {
                List<HeatmapCell> newCells = fetchBackendHeatmap(bbox);

                if (newCells == null || newCells.isEmpty()) {
                    // Fallback to local calculation (Fix B)
                    newCells = calculateLocalHeatmap(bbox);
                    android.util.Log.d("HeatmapOverlay", "Using local offline fallback for heatmap");
                } else {
                    android.util.Log.d("HeatmapOverlay", "Backend heatmap data loaded successfully");
                }

                synchronized (cellsToDraw) {
                    cellsToDraw.clear();
                    if (newCells != null) {
                        cellsToDraw.addAll(newCells);
                    }
                }
                lastComputedBox = bbox;

                mainHandler.post(mapView::invalidate);

            } catch (Exception ignored) {
            } finally {
                isComputing = false;
            }
        });
    }

    private List<HeatmapCell> fetchBackendHeatmap(BoundingBox bbox) {
        try {
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            String url = Constants.HEATMAP_URL + "?bbox=" +
                    bbox.getLonWest() + "," + bbox.getLatSouth() + "," +
                    bbox.getLonEast() + "," + bbox.getLatNorth() +
                    "&hour=" + hour;

            Request request = new Request.Builder().url(url).build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) return null;

                JSONObject geoJson = new JSONObject(response.body().string());
                JSONArray features = geoJson.optJSONArray("features");
                if (features == null) return null;

                List<HeatmapCell> cells = new ArrayList<>();
                for (int i = 0; i < features.length(); i++) {
                    JSONObject feature = features.getJSONObject(i);
                    JSONObject properties = feature.getJSONObject("properties");
                    double danger = properties.getDouble("danger_value");

                    JSONObject geometry = feature.getJSONObject("geometry");
                    JSONArray coords = geometry.getJSONArray("coordinates").getJSONArray(0);

                    // Extract boundaries from Polygon [[lon, lat], ...]
                    double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
                    double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;

                    for (int j = 0; j < coords.length(); j++) {
                        JSONArray point = coords.getJSONArray(j);
                        double lng = point.getDouble(0);
                        double lat = point.getDouble(1);
                        if (lat < minLat) minLat = lat;
                        if (lat > maxLat) maxLat = lat;
                        if (lng < minLng) minLng = lng;
                        if (lng > maxLng) maxLng = lng;
                    }

                    int color;
                    if (danger <= 0.2) color = Color.argb(70, 0, 168, 150);   // Green
                    else if (danger <= 0.4) color = Color.argb(70, 242, 184, 75);  // Yellow
                    else if (danger <= 0.6) color = Color.argb(70, 243, 140, 60);  // Orange
                    else color = Color.argb(85, 229, 72, 77);   // Red

                    cells.add(new HeatmapCell(minLat, maxLat, minLng, maxLng, color));
                }
                return cells;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private List<HeatmapCell> calculateLocalHeatmap(BoundingBox bbox) {
        double stepLat = 0.0018; // ~180m grid cell height
        double stepLng = 0.0018; // ~180m grid cell width

        double minLat = bbox.getLatSouth();
        double maxLat = bbox.getLatNorth();
        double minLng = bbox.getLonWest();
        double maxLng = bbox.getLonEast();

        List<HeatmapCell> newCells = new ArrayList<>();

        for (double lat = minLat; lat < maxLat; lat += stepLat) {
            for (double lng = minLng; lng < maxLng; lng += stepLng) {
                GeoPoint cellCenter = new GeoPoint(lat + stepLat / 2.0, lng + stepLng / 2.0);
                SafetyScoreEngine.SegmentSafetyResult res = SafetyScoreEngine.getInstance()
                        .computePointScore(cellCenter, emergencyPois, safePlaces, incidentReports);

                int color;
                double s = res.totalScore;
                if (s >= 80) {
                    color = Color.argb(70, 0, 168, 150);   // Green / Teal
                } else if (s >= 60) {
                    color = Color.argb(70, 242, 184, 75);  // Yellow
                } else if (s >= 40) {
                    color = Color.argb(70, 243, 140, 60);  // Orange
                } else {
                    color = Color.argb(85, 229, 72, 77);   // Red
                }

                newCells.add(new HeatmapCell(lat, lat + stepLat, lng, lng + stepLng, color));
            }
        }
        return newCells;
    }
}
