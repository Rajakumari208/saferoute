package com.example.saferoute;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TripLogDao {
    @Insert
    void insert(TripLog log);

    @Query("SELECT * FROM trip_logs ORDER BY id DESC")
    List<TripLog> getAll();

    @Query("DELETE FROM trip_logs")
    void clearAll();
}
