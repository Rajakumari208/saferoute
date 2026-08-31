package com.example.saferoute;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface CachedRoadSegmentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<CachedRoadSegment> segments);

    @Query("SELECT * FROM cached_road_segments")
    List<CachedRoadSegment> getAll();

    @Query("SELECT MAX(lastSyncedAt) FROM cached_road_segments")
    long getMaxLastSyncedAt();

    @Query("DELETE FROM cached_road_segments")
    void clearAll();
}
