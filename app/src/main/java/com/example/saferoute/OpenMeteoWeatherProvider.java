package com.example.saferoute;

import android.util.Log;
import org.json.JSONObject;
import java.io.IOException;
import java.util.Locale;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class OpenMeteoWeatherProvider implements WeatherProvider {

    private static final String TAG = "OpenMeteoWeatherProvider";
    private final OkHttpClient httpClient;

    public OpenMeteoWeatherProvider() {
        this.httpClient = SafeRouteApplication.getHttpClient();
    }

    @Override
    public void fetchCurrentWeather(double lat, double lon, WeatherCallback callback) {
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
                lat, lon);

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "SafeRoute/1.0 (Android)")
                .get()
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "Open-Meteo weather fetch failed", e);
                if (callback != null) callback.onFailure(e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful() || response.body() == null) {
                    if (callback != null) callback.onFailure(new IOException("HTTP " + response.code()));
                    return;
                }

                try {
                    String body = response.body().string();
                    JSONObject json = new JSONObject(body);
                    JSONObject current = json.optJSONObject("current_weather");

                    if (current != null) {
                        double temp = current.optDouble("temperature", 25.0);
                        int weatherCode = current.optInt("weathercode", 0);
                        
                        // Map WMO weather codes to visibility scale (1.0 = clear, 0.4 = fog/heavy rain)
                        double visibilityScale = 1.0;
                        String condition = "Clear";

                        if (weatherCode >= 45 && weatherCode <= 48) {
                            condition = "Fog";
                            visibilityScale = 0.5;
                        } else if (weatherCode >= 51 && weatherCode <= 67) {
                            condition = "Rain";
                            visibilityScale = 0.7;
                        } else if (weatherCode >= 80 && weatherCode <= 99) {
                            condition = "Thunderstorm / Heavy Rain";
                            visibilityScale = 0.4;
                        }

                        if (callback != null) callback.onSuccess(condition, temp, visibilityScale);
                    } else {
                        if (callback != null) callback.onSuccess("Clear", 25.0, 1.0);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing Open-Meteo response", e);
                    if (callback != null) callback.onFailure(e);
                }
            }
        });
    }
}
