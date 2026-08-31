package com.example.saferoute;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {
        CachedRoadSegment.class,
        CachedCommunityReport.class,
        QueuedSms.class,
        TripLog.class,
        CachedCircleReport.class
}, version = 7, exportSchema = false)
public abstract class SafetyCacheDb extends RoomDatabase {

    private static volatile SafetyCacheDb INSTANCE;

    public abstract CachedRoadSegmentDao cachedRoadSegmentDao();
    public abstract CachedCommunityReportDao cachedCommunityReportDao();
    public abstract QueuedSmsDao queuedSmsDao();
    public abstract TripLogDao tripLogDao();
    public abstract CachedCircleReportDao cachedCircleReportDao();

    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN nearbyAlerts TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN highRiskSegmentsPassed INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN riskSummary TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN distanceKm REAL NOT NULL DEFAULT 0.0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN routeUsed TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN checkInTriggered INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN safetyScore INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE cached_community_reports ADD COLUMN photoUrl TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE cached_community_reports ADD COLUMN isPendingSync INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN nearbyAlerts TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN highRiskSegmentsPassed INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN riskSummary TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN distanceKm REAL NOT NULL DEFAULT 0.0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN routeUsed TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN checkInTriggered INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE trip_logs ADD COLUMN safetyScore INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE cached_community_reports ADD COLUMN photoUrl TEXT"); } catch (Exception ignored) {}
            try { database.execSQL("ALTER TABLE cached_community_reports ADD COLUMN isPendingSync INTEGER NOT NULL DEFAULT 0"); } catch (Exception ignored) {}

            database.execSQL("CREATE TABLE IF NOT EXISTS cached_circle_reports (" +
                    "reportId TEXT NOT NULL PRIMARY KEY, " +
                    "uid TEXT, " +
                    "latitude REAL NOT NULL, " +
                    "longitude REAL NOT NULL, " +
                    "type TEXT, " +
                    "description TEXT, " +
                    "createdAt INTEGER NOT NULL, " +
                    "confirmedCount INTEGER NOT NULL, " +
                    "photoUrl TEXT)");
        }
    };

    public static final Migration MIGRATION_5_7 = new Migration(5, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            MIGRATION_5_6.migrate(database);
            MIGRATION_6_7.migrate(database);
        }
    };

    public static SafetyCacheDb getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (SafetyCacheDb.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(context.getApplicationContext(),
                                    SafetyCacheDb.class, "safety_cache_db")
                            .allowMainThreadQueries()
                            .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_5_7)
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
