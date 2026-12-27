package com.bmodev.xhtv.data;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

public class WeatherRepository {

    public static class Result {
        public final String temp;
        public final int code;
        public final String city;
        public final double lat;
        public final double lon;

        public Result(String temp, int code, String city, double lat, double lon) {
            this.temp = temp;
            this.code = code;
            this.city = city;
            this.lat = lat;
            this.lon = lon;
        }
    }

    public interface Callback {
        void onWeather(Result result);
    }

    private static final long CACHE_MS = 30L * 60L * 1000L;
    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);

    public static void fetchIfNeeded(final Prefs prefs, final boolean force, final Callback cb) {
        long age = System.currentTimeMillis() - prefs.getWeatherTimestamp();
        if (!force && !prefs.getWeatherTemp().isEmpty() && age < CACHE_MS) {
            cb.onWeather(new Result(
                    prefs.getWeatherTemp(),
                    prefs.getWeatherCode(),
                    prefs.getWeatherCity(),
                    prefs.getWeatherLat(),
                    prefs.getWeatherLon()
            ));
            return;
        }
        if (!IN_FLIGHT.compareAndSet(false, true)) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    double lat = prefs.getWeatherLat();
                    double lon = prefs.getWeatherLon();
                    String city = prefs.getWeatherCity();

                    if (Double.isNaN(lat) || Double.isNaN(lon)) {
                        try {
                            String geoJson = httpGet("https://ipwho.is/");
                            JSONObject g = new JSONObject(geoJson);
                            if (g.optBoolean("success", false)) {
                                lat = g.getDouble("latitude");
                                lon = g.getDouble("longitude");
                                city = g.optString("city", "");
                            }
                        } catch (Throwable ignored) {}
                    }

                    // Fallback to Ecuador (Guayaquil) matching TV timezone if geolocation blocked
                    if (Double.isNaN(lat) || Double.isNaN(lon)) {
                        lat = -2.1894;
                        lon = -79.8891;
                        city = "Guayaquil";
                    }

                    String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                            + "&longitude=" + lon
                            + "&current=temperature_2m,weather_code&timezone=auto";
                    String wxJson = httpGet(url);
                    JSONObject wx = new JSONObject(wxJson);
                    JSONObject current = wx.getJSONObject("current");
                    int tempC = (int) Math.round(current.getDouble("temperature_2m"));
                    int code = current.optInt("weather_code", 2);
                    String tempStr = tempC + "°";

                    prefs.saveWeather(tempStr, code, city, lat, lon);
                    cb.onWeather(new Result(tempStr, code, city, lat, lon));
                } catch (Throwable ignored) {
                    if (!prefs.getWeatherTemp().isEmpty()) {
                        cb.onWeather(new Result(
                                prefs.getWeatherTemp(),
                                prefs.getWeatherCode(),
                                prefs.getWeatherCity(),
                                prefs.getWeatherLat(),
                                prefs.getWeatherLon()
                        ));
                    }
                } finally {
                    IN_FLIGHT.set(false);
                }
            }
        }).start();
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestProperty("User-Agent", "xh-tv-launcher/0.3");
        try {
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new java.io.IOException("HTTP " + status);
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                return sb.toString();
            }
        } finally {
            conn.disconnect();
        }
    }
}
