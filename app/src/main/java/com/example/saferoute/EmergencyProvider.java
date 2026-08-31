package com.example.saferoute;

import android.content.Context;

public interface EmergencyProvider {
    interface TriggerCallback {
        void onSOSActivated(String triggerType);
    }
    void startEmergencyMonitoring(Context context, TriggerCallback callback);
    void stopEmergencyMonitoring(Context context);
    boolean isMonitoringActive();
}
