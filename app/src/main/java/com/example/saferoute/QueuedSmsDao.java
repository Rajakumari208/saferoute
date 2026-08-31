package com.example.saferoute;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface QueuedSmsDao {
    @Insert
    void insert(QueuedSms sms);

    @Query("SELECT * FROM queued_sms")
    List<QueuedSms> getAll();

    @Delete
    void delete(QueuedSms sms);

    @Query("DELETE FROM queued_sms")
    void clearAll();
}
