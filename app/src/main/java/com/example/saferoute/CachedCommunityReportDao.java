package com.example.saferoute;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface CachedCommunityReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<CachedCommunityReport> reports);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CachedCommunityReport report);

    @Query("SELECT * FROM cached_community_reports")
    List<CachedCommunityReport> getAll();

    @Query("SELECT * FROM cached_community_reports WHERE createdAt >= :timeThreshold")
    List<CachedCommunityReport> getRecent(long timeThreshold);

    @Query("DELETE FROM cached_community_reports")
    void clearAll();
}
