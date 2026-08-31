package com.example.saferoute;

public interface WeatherProvider {
    interface WeatherCallback {
        void onSuccess(String condition, double temp, double visibilityScale);
        void onFailure(Throwable t);
    }
    void fetchCurrentWeather(double lat, double lon, WeatherCallback callback);
}
