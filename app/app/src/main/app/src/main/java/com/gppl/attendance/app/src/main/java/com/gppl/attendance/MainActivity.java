package com.gppl.attendance;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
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
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class MainActivity extends AppCompatActivity {

    // APNA GOOGLE APPS SCRIPT /exec LINK YAHAN PASTE KAREIN:
    public static final String SCRIPT_URL = "https://script.google.com/macros/s/AKfycbxhvKGb-Dccj0-wbjT8rWYvfJ9wl2t26H-pYe8sqcJkfnmR0_A0xEHvJL7ogP6xuzVZ/exec";

    private EditText nameInput;
    private TextView statusText;
    private FusedLocationProviderClient fusedLocationClient;
    private String deviceId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences("GPPLPrefs", MODE_PRIVATE);
        deviceId = prefs.getString("deviceId", null);
        if (deviceId == null) {
            deviceId = "GPPL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            prefs.edit().putString("deviceId", deviceId).apply();
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));
        root.setPadding(60, 100, 60, 60);

        TextView title = new TextView(this);
        title.setText("GPPL Attendance");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("100m Geofence • Auto-Sync Every 30 Min\nDevice ID: " + deviceId);
        subtitle.setTextColor(Color.parseColor("#94A3B8"));
        subtitle.setTextSize(13);
        subtitle.setPadding(0, 12, 0, 50);
        root.addView(subtitle);

        nameInput = new EditText(this);
        nameInput.setHint("Enter Employee Full Name");
        nameInput.setHintTextColor(Color.parseColor("#64748B"));
        nameInput.setTextColor(Color.WHITE);
        nameInput.setBackgroundColor(Color.parseColor("#1E293B"));
        nameInput.setPadding(40, 40, 40, 40);
        nameInput.setText(prefs.getString("empName", ""));
        root.addView(nameInput);

        Button btnIn = createBtn("CHECK IN", "#22C55E");
        btnIn.setOnClickListener(v -> handleAction("Check In"));
        root.addView(btnIn);

        Button btnOut = createBtn("CHECK OUT", "#EF4444");
        btnOut.setOnClickListener(v -> handleAction("Check Out"));
        root.addView(btnOut);

        Button btnBgPerm = createBtn("ENABLE 30-MIN BACKGROUND GPS", "#2563EB");
        btnBgPerm.setOnClickListener(v -> requestAllPermissions());
        root.addView(btnBgPerm);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#CBD5E1"));
        statusText.setTextSize(14);
        statusText.setPadding(0, 40, 0, 0);
        statusText.setGravity(Gravity.CENTER);
        root.addView(statusText);

        setContentView(root);
        requestAllPermissions();
        start30MinTracker();
    }

    private Button createBtn(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(hexColor));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 32, 0, 0);
        b.setLayoutParams(lp);
        b.setPadding(20, 36, 20, 36);
        return b;
    }

    private void requestAllPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            }, 101);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            }, 102);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        }
    }

    private void start30MinTracker() {
        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build();

        PeriodicWorkRequest work = new PeriodicWorkRequest.Builder(
            LocationWorker.class, 30, TimeUnit.MINUTES
        ).setConstraints(constraints).build();

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "GPPL_30MIN_TRACKER",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        );
    }

    private void handleAction(String action) {
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            statusText.setText("Please enter your name first.");
            return;
        }
        getSharedPreferences("GPPLPrefs", MODE_PRIVATE).edit().putString("empName", name).apply();
        start30MinTracker();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestAllPermissions();
            statusText.setText("Grant Location permission and tap again.");
            return;
        }

        statusText.setText("Fetching GPS & syncing...");
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener(loc -> new Thread(() -> {
                double lat = loc != null ? loc.getLatitude() : 0.0;
                double lng = loc != null ? loc.getLongitude() : 0.0;
                String resp = sendPayload(
                    name, action, deviceId, Build.MANUFACTURER + " " + Build.MODEL, lat, lng
                );
                runOnUiThread(() -> {
                    try {
                        JSONObject obj = new JSONObject(resp);
                        statusText.setText(obj.optString("message", resp));
                    } catch (Exception e) {
                        statusText.setText(resp);
                    }
                });
            }).start());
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
            Scanner s = new Scanner(
                code >= 400 ? conn.getErrorStream() : conn.getInputStream()
            ).useDelimiter("\\A");
            return s.hasNext() ? s.next() : "{\"status\":\"error\",\"message\":\"Empty response\"}";
        } catch (Exception e) {
            return "{\"status\":\"error\",\"message\":\"Network error: " + e.getMessage() + "\"}";
        }
    }

    public static class LocationWorker extends Worker {
        public LocationWorker(@NonNull Context context, @NonNull WorkerParameters params) {
            super(context, params);
        }

        @NonNull
        @Override
        public Result doWork() {
            Context ctx = getApplicationContext();
            SharedPreferences prefs = ctx.getSharedPreferences("GPPLPrefs", Context.MODE_PRIVATE);
            String empName = prefs.getString("empName", "");
            String devId = prefs.getString("deviceId", "");

            if (empName.isEmpty() || devId.isEmpty()) {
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

            sendPayload(empName, "AUTO_PING", devId, Build.MANUFACTURER + " " + Build.MODEL, lat, lng);
            return Result.success();
        }
    }
}
