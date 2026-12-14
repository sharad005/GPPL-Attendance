package com.gppl.attendance;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Tasks;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public class LocationWorker extends Worker {

    public static final String SCRIPT_URL = "Phttps://docs.google.com/spreadsheets/d/1LlU9mgVybKHtGBQQ6sleaAf28G2ntvzZA7DM4oyljqs/edit?gid=442698116#gid=442698116ASTE_YOUR_GOOGLE_APPS_SCRIPT_WEB_APP_URL_HERE";

    public LocationWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        SharedPreferences prefs = ctx.getSharedPreferences("GPPLPrefs", Context.MODE_PRIVATE);
        String empName = prefs.getString("empName", "");
        String deviceId = prefs.getString("deviceId", "");

        if (empName.isEmpty() || deviceId.isEmpty()) {
            return Result.success();
        }

        double lat = 0.0;
        double lng = 0.0;

        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                FusedLocationProviderClient client = LocationServices.getFusedLocationProviderClient(ctx);
                Location loc = Tasks.await(client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null), 15, TimeUnit.SECONDS);
                if (loc == null) {
                    loc = Tasks.await(client.getLastLocation(), 5, TimeUnit.SECONDS);
                }
                if (loc != null) {
                    lat = loc.getLatitude();
                    lng = loc.getLongitude();
                }
            } catch (Exception ignored) {}
        }

        sendPayload(empName, "AUTO_PING", deviceId, Build.MANUFACTURER + " " + Build.MODEL, lat, lng);
        return Result.success();
    }

    public static String sendPayload(String name, String action, String deviceId, String deviceInfo, double lat, double lng) {
        try {
            JSONObject json = new JSONObject();
            json.put("name", name);
            json.put("action", action);
            json.put("deviceId", deviceId);
            json.put("deviceInfo", deviceInfo);
            json.put("lat", lat);
            json.put("lng", lng);

            URL url = new URL(SCRIPT_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            conn.setDoOutput(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            java.util.Scanner s = new java.util.Scanner(
                code >= 400 ? conn.getErrorStream() : conn.getInputStream()
            ).useDelimiter("\\A");
            return s.hasNext() ? s.next() : "{\"status\":\"error\",\"message\":\"Empty response\"}";
        } catch (Exception e) {
            return "{\"status\":\"error\",\"message\":\"Network error: " + e.getMessage() + "\"}";
        }
    }
}