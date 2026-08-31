package com.example.saferoute;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface CachedCircleReportDao {
    @Query("SELECT * FROM cached_circle_reports ORDER BY createdAt DESC")
    List<CachedCircleReport> getAll();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<CachedCircleReport> reports);

    @Query("DELETE FROM cached_circle_reports")
    void deleteAll();
}
