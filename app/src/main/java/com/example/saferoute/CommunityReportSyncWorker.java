package com.example.saferoute;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class CommunityReportSyncWorker extends Worker {

    public CommunityReportSyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        long sevenDaysAgo = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000L);
        Timestamp timestamp = new Timestamp(new Date(sevenDaysAgo));

        try {
            QuerySnapshot snapshot = Tasks.await(firestore.collection("communityReports")
                    .whereGreaterThan("createdAt", timestamp)
                    .get());

            List<CachedCommunityReport> reportList = new ArrayList<>();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                CommunityReport report = doc.toObject(CommunityReport.class);
                if (report != null && report.getLocation() != null) {
                    CachedCommunityReport cached = new CachedCommunityReport();
                    cached.reportId = report.getReportId();
                    cached.uid = report.getUid();
                    cached.latitude = report.getLocation().getLatitude();
                    cached.longitude = report.getLocation().getLongitude();
                    cached.type = report.getType();
                    cached.description = report.getDescription();
                    cached.createdAt = report.getCreatedAt().toDate().getTime();
                    cached.confirmedCount = report.getConfirmedCount();
                    cached.photoUrl = report.getPhotoUrl();
                    reportList.add(cached);
                }
            }

            SafetyCacheDb db = SafetyCacheDb.getInstance(getApplicationContext());
            db.cachedCommunityReportDao().clearAll();
            db.cachedCommunityReportDao().insertAll(reportList);
            return Result.success();
        } catch (Exception e) {
            e.printStackTrace();
            return Result.retry();
        }
    }
}
