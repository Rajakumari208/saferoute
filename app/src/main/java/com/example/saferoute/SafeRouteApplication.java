package com.example.saferoute;

import android.app.Application;
import android.preference.PreferenceManager;
import okhttp3.OkHttpClient;
import org.osmdroid.config.Configuration;
import java.io.File;

public class SafeRouteApplication extends Application {
    private static OkHttpClient httpClient;

    public static OkHttpClient getHttpClient() {
        if (httpClient == null) {
            httpClient = new OkHttpClient();
        }
        return httpClient;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        // Configure osmdroid before any MapView is created
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this));

        // Initialize System Notification Channels
        AppNotificationChannels.initChannels(this);

        // Initialize Chennai Zone Crime Statistics Provider
        ChennaiZoneCrimeProvider.getInstance().init(this);
        
        Configuration.getInstance().setUserAgentValue(
            "SafeRoute-Android-App/1.0 (" + getPackageName() + ")"
        );

        // Map Performance Optimizations (200MB Disk Tile Cache)
        Configuration.getInstance().setCacheMapTileCount((short) 32);
        Configuration.getInstance().setTileDownloadThreads((short) 8);
        Configuration.getInstance().setTileFileSystemCacheMaxBytes(200L * 1024 * 1024); // 200MB cache cap

        File baseDir = getExternalFilesDir(null);
        if (baseDir != null) {
            File osmdroidDir = new File(baseDir, "osmdroid");
            if (!osmdroidDir.exists()) {
                osmdroidDir.mkdirs();
            }
            Configuration.getInstance().setOsmdroidBasePath(osmdroidDir);
            
            File tileCache = new File(osmdroidDir, "tiles");
            if (!tileCache.exists()) {
                tileCache.mkdirs();
            }
            Configuration.getInstance().setOsmdroidTileCache(tileCache);
        }

        // Setup Global Uncaught Exception Handler for crash logging
        Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File logFile = new File(getExternalFilesDir(null), "crash_log.txt");
                java.io.FileWriter writer = new java.io.FileWriter(logFile, true);
                writer.write("--- CRASH AT " + new java.util.Date() + " ---\n");
                writer.write("Thread: " + thread.getName() + " (ID: " + thread.getId() + ")\n");
                java.io.PrintWriter printWriter = new java.io.PrintWriter(writer);
                throwable.printStackTrace(printWriter);
                writer.write("\n========================================\n\n");
                writer.close();
                android.util.Log.e("SafeRouteApp", "Uncaught exception logged to " + logFile.getAbsolutePath(), throwable);
            } catch (Exception ignored) {}

            if (defaultHandler != null) {
                defaultHandler.uncaughtException(thread, throwable);
            }
        });
    }
}

