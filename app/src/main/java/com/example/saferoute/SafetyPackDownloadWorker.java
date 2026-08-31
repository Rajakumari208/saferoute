package com.example.saferoute;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class SafetyPackDownloadWorker extends Worker {

    public SafetyPackDownloadWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        double lat = getInputData().getDouble("latitude", Double.NaN);
        double lon = getInputData().getDouble("longitude", Double.NaN);

        if (Double.isNaN(lat) || Double.isNaN(lon)) {
            return Result.failure(); // Fail gracefully when real location is unavailable
        }

        // Define a 0.3 degree (~30km) bounding box around current location
        double minLat = lat - 0.15;
        double maxLat = lat + 0.15;
        double minLon = lon - 0.15;
        double maxLon = lon + 0.15;

        String bbox = minLon + "," + minLat + "," + maxLon + "," + maxLat;

        boolean success = SafetyPackRepository.getInstance(getApplicationContext()).downloadPack(bbox);
        return success ? Result.success() : Result.retry();
    }
}
