package com.example.saferoute;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "queued_sms")
public class QueuedSms {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String phone;
    public String message;

    public QueuedSms() {}

    @androidx.room.Ignore
    public QueuedSms(String phone, String message) {
        this.phone = phone;
        this.message = message;
    }
}
