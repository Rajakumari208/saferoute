package com.example.saferoute;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class DefaultCommunityProvider implements CommunityProvider {

    private static final String TAG = "DefaultCommunityProvider";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final Context context;
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final OkHttpClient client = SafeRouteApplication.getHttpClient();

    private static final Map<String, List<Long>> userReportTimestamps = new java.util.HashMap<>();

    public DefaultCommunityProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public void fetchReports(QueryCallback callback) {
        long twoDaysAgoMs = System.currentTimeMillis() - (48 * 60 * 60 * 1000L);
        Timestamp recencyCutoff = new Timestamp(new Date(twoDaysAgoMs));

        db.collection("communityReports")
                .whereGreaterThanOrEqualTo("createdAt", recencyCutoff)
                .limit(50)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    List<CommunityReport> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        try {
                            String id = doc.getId();
                            String uid = doc.getString("uid");
                            com.google.firebase.firestore.GeoPoint geo = doc.getGeoPoint("location");
                            String type = doc.getString("type");
                            String desc = doc.getString("description");
                            Timestamp ts = doc.getTimestamp("createdAt");
                            Long conf = doc.getLong("confirmedCount");
                            int confirmedCount = conf != null ? conf.intValue() : 0;

                            if (geo != null && type != null) {
                                CommunityReport r = new CommunityReport(id, uid, geo, type, desc, ts);
                                r.setConfirmedCount(confirmedCount);
                                List<String> confirmedBy = (List<String>) doc.get("confirmedByUids");
                                if (confirmedBy != null) r.setConfirmedByUids(confirmedBy);
                                list.add(r);
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "Error parsing Firestore report document", e);
                        }
                    }

                    new Thread(() -> {
                        try {
                            List<CachedCommunityReport> cachedList = new ArrayList<>();
                            for (CommunityReport r : list) {
                                CachedCommunityReport c = new CachedCommunityReport();
                                c.reportId = r.getReportId() != null ? r.getReportId() : "rep_" + System.currentTimeMillis();
                                c.uid = r.getUid();
                                c.latitude = r.getLocation() != null ? r.getLocation().getLatitude() : 0.0;
                                c.longitude = r.getLocation() != null ? r.getLocation().getLongitude() : 0.0;
                                c.type = r.getType();
                                c.description = r.getDescription();
                                c.createdAt = r.getCreatedAt() != null ? r.getCreatedAt().toDate().getTime() : System.currentTimeMillis();
                                c.confirmedCount = r.getConfirmedCount();
                                cachedList.add(c);
                            }
                            SafetyCacheDb.getInstance(context).cachedCommunityReportDao().insertAll(cachedList);
                        } catch (Exception e) {
                            Log.e(TAG, "Room DB cache save failed for community reports", e);
                        }
                    }).start();

                    if (callback != null) callback.onSuccess(list, false);
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "Firestore fetch failed, falling back to local Room DB cache: " + e.getMessage());
                    fetchFromRoomCache(callback);
                });
    }

    private void fetchFromRoomCache(QueryCallback callback) {
        new Thread(() -> {
            try {
                List<CachedCommunityReport> cached = SafetyCacheDb.getInstance(context).cachedCommunityReportDao().getAll();
                List<CommunityReport> list = new ArrayList<>();
                for (CachedCommunityReport c : cached) {
                    com.google.firebase.firestore.GeoPoint geo = new com.google.firebase.firestore.GeoPoint(c.latitude, c.longitude);
                    Timestamp ts = new Timestamp(new Date(c.createdAt));
                    CommunityReport r = new CommunityReport(c.reportId, c.uid, geo, c.type, c.description, ts);
                    r.setConfirmedCount(c.confirmedCount);
                    list.add(r);
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(list, true);
                });
            } catch (Exception ex) {
                Log.e(TAG, "Room cache fallback fetch failed", ex);
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onFailure(ex);
                });
            }
        }).start();
    }

    @Override
    public void submitReport(CommunityReport report, ActionCallback callback) {
        String uid = report != null ? report.getUid() : null;
        if (uid == null) {
            uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
            if (report != null) report.setUid(uid);
        }

        if (uid != null) {
            long now = System.currentTimeMillis();
            List<Long> timestamps = userReportTimestamps.get(uid);
            if (timestamps == null) {
                timestamps = new ArrayList<>();
                userReportTimestamps.put(uid, timestamps);
            }
            // Remove entries older than 10 minutes (600,000 ms)
            List<Long> recent = new ArrayList<>();
            for (Long t : timestamps) {
                if (now - t < 600000L) recent.add(t);
            }
            userReportTimestamps.put(uid, recent);

            if (recent.size() >= 3) {
                Log.w(TAG, "Rate limit exceeded for user " + uid + ": max 3 reports per 10 minutes");
                if (callback != null) callback.onFailure(new Exception("Rate limit exceeded: You can submit at most 3 reports every 10 minutes."));
                return;
            }
            recent.add(now);
        }

        if (report == null) {
            if (callback != null) callback.onFailure(new Exception("Invalid report"));
            return;
        }

        String docId = report.getReportId() != null && !report.getReportId().isEmpty() 
                ? report.getReportId() 
                : db.collection("communityReports").document().getId();
        report.setReportId(docId);

        java.util.Map<String, Object> map = new java.util.HashMap<>();
        map.put("reportId", docId);
        map.put("uid", uid);
        map.put("reporter_id", uid);
        map.put("location", report.getLocation());
        map.put("type", report.getType());
        map.put("description", report.getDescription());
        map.put("createdAt", report.getCreatedAt() != null ? report.getCreatedAt() : com.google.firebase.Timestamp.now());
        map.put("confirmedCount", report.getConfirmedCount());
        if (report.getPhotoUrl() != null) {
            map.put("photoUrl", report.getPhotoUrl());
        }

        db.collection("communityReports").document(docId)
                .set(map)
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "Report successfully written to Firestore: " + docId);
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "Firestore write failed/offline, saving to local Room cache: " + e.getMessage());
                    cachePendingReportLocally(report, callback);
                });
    }

    private void cachePendingReportLocally(CommunityReport report, ActionCallback callback) {
        new Thread(() -> {
            try {
                CachedCommunityReport c = new CachedCommunityReport();
                c.reportId = report.getReportId() != null ? report.getReportId() : "pending_" + System.currentTimeMillis();
                c.uid = report.getUid();
                c.latitude = report.getLocation() != null ? report.getLocation().getLatitude() : 0.0;
                c.longitude = report.getLocation() != null ? report.getLocation().getLongitude() : 0.0;
                c.type = report.getType();
                c.description = report.getDescription();
                c.createdAt = report.getCreatedAt() != null ? report.getCreatedAt().toDate().getTime() : System.currentTimeMillis();
                c.confirmedCount = report.getConfirmedCount();
                c.isPendingSync = true;

                SafetyCacheDb.getInstance(context).cachedCommunityReportDao().insert(c);

                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess();
                });
            } catch (Exception ex) {
                Log.e(TAG, "Failed to save pending report locally", ex);
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onFailure(ex);
                });
            }
        }).start();
    }

    @Override
    public void fetchCircleReports(QueryCallback callback) {
        String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            if (callback != null) callback.onSuccess(new ArrayList<>(), false);
            return;
        }

        db.collection("Users").document(uid).collection("connections")
                .whereEqualTo("status", "accepted")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    List<String> connectedUids = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        String cUid = doc.getString("connectedUid");
                        if (cUid == null) cUid = doc.getId();
                        connectedUids.add(cUid);
                    }

                    if (connectedUids.isEmpty()) {
                        if (callback != null) callback.onSuccess(new ArrayList<>(), false);
                        return;
                    }

                    int batchSize = 30;
                    List<CommunityReport> allCircleReports = new ArrayList<>();
                    int totalBatches = (int) Math.ceil((double) connectedUids.size() / batchSize);
                    final int[] completedBatches = {0};

                    for (int i = 0; i < connectedUids.size(); i += batchSize) {
                        int end = Math.min(i + batchSize, connectedUids.size());
                        List<String> batch = connectedUids.subList(i, end);

                        db.collection("communityReports")
                                .whereIn("uid", batch)
                                .limit(50)
                                .get()
                                .addOnSuccessListener(reportSnapshots -> {
                                    for (QueryDocumentSnapshot doc : reportSnapshots) {
                                        try {
                                            String id = doc.getId();
                                            String rUid = doc.getString("uid");
                                            if (rUid == null) rUid = doc.getString("reporter_id");
                                            com.google.firebase.firestore.GeoPoint geo = doc.getGeoPoint("location");
                                            String type = doc.getString("type");
                                            String desc = doc.getString("description");
                                            Timestamp ts = doc.getTimestamp("createdAt");
                                            Long conf = doc.getLong("confirmedCount");
                                            int confirmedCount = conf != null ? conf.intValue() : 0;

                                            if (geo != null && type != null) {
                                                CommunityReport r = new CommunityReport(id, rUid, geo, type, desc, ts);
                                                r.setConfirmedCount(confirmedCount);
                                                List<String> confirmedBy = (List<String>) doc.get("confirmedByUids");
                                                if (confirmedBy != null) r.setConfirmedByUids(confirmedBy);
                                                allCircleReports.add(r);
                                            }
                                        } catch (Exception e) {
                                            Log.e(TAG, "Error parsing circle report", e);
                                        }
                                    }

                                    synchronized (completedBatches) {
                                        completedBatches[0]++;
                                        if (completedBatches[0] >= totalBatches) {
                                            java.util.Collections.sort(allCircleReports, (r1, r2) -> {
                                                if (r1.getCreatedAt() == null || r2.getCreatedAt() == null) return 0;
                                                return r2.getCreatedAt().compareTo(r1.getCreatedAt());
                                            });

                                            new Thread(() -> {
                                                try {
                                                    List<CachedCircleReport> circleCached = new ArrayList<>();
                                                    for (CommunityReport r : allCircleReports) {
                                                        CachedCircleReport c = new CachedCircleReport();
                                                        c.reportId = r.getReportId() != null ? r.getReportId() : "circle_" + System.currentTimeMillis();
                                                        c.uid = r.getUid();
                                                        c.latitude = r.getLocation() != null ? r.getLocation().getLatitude() : 0.0;
                                                        c.longitude = r.getLocation() != null ? r.getLocation().getLongitude() : 0.0;
                                                        c.type = r.getType();
                                                        c.description = r.getDescription();
                                                        c.createdAt = r.getCreatedAt() != null ? r.getCreatedAt().toDate().getTime() : System.currentTimeMillis();
                                                        c.confirmedCount = r.getConfirmedCount();
                                                        circleCached.add(c);
                                                    }
                                                    SafetyCacheDb.getInstance(context).cachedCircleReportDao().deleteAll();
                                                    SafetyCacheDb.getInstance(context).cachedCircleReportDao().insertAll(circleCached);
                                                } catch (Exception ex) {
                                                    Log.e(TAG, "Circle reports Room cache save failed", ex);
                                                }
                                            }).start();

                                            if (callback != null) callback.onSuccess(allCircleReports, false);
                                        }
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    synchronized (completedBatches) {
                                        completedBatches[0]++;
                                        if (completedBatches[0] >= totalBatches) {
                                            fetchCircleFromRoomCache(callback);
                                        }
                                    }
                                });
                    }
                })
                .addOnFailureListener(e -> fetchCircleFromRoomCache(callback));
    }

    private void fetchCircleFromRoomCache(QueryCallback callback) {
        new Thread(() -> {
            try {
                List<CachedCircleReport> cached = SafetyCacheDb.getInstance(context).cachedCircleReportDao().getAll();
                List<CommunityReport> list = new ArrayList<>();
                for (CachedCircleReport c : cached) {
                    com.google.firebase.firestore.GeoPoint geo = new com.google.firebase.firestore.GeoPoint(c.latitude, c.longitude);
                    Timestamp ts = new Timestamp(new Date(c.createdAt));
                    CommunityReport r = new CommunityReport(c.reportId, c.uid, geo, c.type, c.description, ts);
                    r.setConfirmedCount(c.confirmedCount);
                    list.add(r);
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(list, true);
                });
            } catch (Exception ex) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onFailure(ex);
                });
            }
        }).start();
    }

    @Override
    public void confirmReport(String id, String userUid, ActionCallback callback) {
        if (id == null || id.isEmpty()) {
            if (callback != null) callback.onFailure(new Exception("Invalid report ID"));
            return;
        }

        String uidToUse = userUid != null ? userUid : com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
        if (uidToUse == null) {
            if (callback != null) callback.onFailure(new Exception("User not authenticated"));
            return;
        }

        db.collection("communityReports").document(id).get()
                .addOnSuccessListener(doc -> {
                    if (doc == null || !doc.exists()) {
                        if (callback != null) callback.onFailure(new Exception("Report not found"));
                        return;
                    }

                    String authorUid = doc.getString("uid");
                    if (authorUid == null) authorUid = doc.getString("reporter_id");

                    if (uidToUse.equals(authorUid)) {
                        if (callback != null) callback.onFailure(new Exception("You cannot confirm your own report"));
                        return;
                    }

                    List<String> confirmedBy = (List<String>) doc.get("confirmedByUids");
                    if (confirmedBy != null && confirmedBy.contains(uidToUse)) {
                        if (callback != null) callback.onFailure(new Exception("You have already confirmed this report"));
                        return;
                    }

                    Map<String, Object> updates = new java.util.HashMap<>();
                    updates.put("confirmedCount", com.google.firebase.firestore.FieldValue.increment(1));
                    updates.put("confirmedByUids", com.google.firebase.firestore.FieldValue.arrayUnion(uidToUse));

                    db.collection("communityReports").document(id)
                            .update(updates)
                            .addOnSuccessListener(aVoid -> {
                                if (callback != null) callback.onSuccess();
                            })
                            .addOnFailureListener(e -> {
                                if (callback != null) callback.onFailure(e);
                            });
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onFailure(e);
                });
    }

    @Override public void disputeReport(String id, ActionCallback c) {}
}
