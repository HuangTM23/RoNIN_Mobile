package com.example.roninnav;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "RoNIN";
    private static final int PERMISSION_REQUEST_CODE = 100;

    private RoNINModelONNX roninModel;
    private SensorInputManager sensorManager;
    private String lastStatus = "Initializing...";
    private String lastResult = "Waiting for start...";

    private TrajectoryView trajectoryView;
    private VelocityChartView velocityChartView;
    private SensorChartView accelChartView;
    private SensorChartView gyroChartView;
    
    private boolean isPaused = true; // Start in paused state
    private ImageButton btnStartPause;

    // Data Logging
    private BufferedWriter dataLogger;
    private float currentVelX = 0f;
    private float currentVelY = 0f;
    private float currentPosX = 0f;
    private float currentPosY = 0f;

    // Handler for periodic UI updates (0.5s refresh)
    private Handler uiUpdateHandler;
    private Runnable uiUpdateRunnable;

    // WakeLock to keep device awake during operation
    private PowerManager.WakeLock wakeLock;

    private TextView debugStatusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep screen on while app is running
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Acquire WakeLock to keep CPU awake
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "roninnav:wakelock");
        wakeLock.acquire();

        // Root layout
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF5F5F5); // Light gray background

        // Vertical content container
        android.widget.LinearLayout vertical = new android.widget.LinearLayout(this);
        vertical.setOrientation(android.widget.LinearLayout.VERTICAL);
        vertical.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. Custom Title Bar
        RelativeLayout titleBar = new RelativeLayout(this);
        titleBar.setBackgroundColor(0xFFFFFFFF);
        titleBar.setPadding(32, 24, 32, 24);
        titleBar.setElevation(8f);

        TextView titleText = new TextView(this);
        titleText.setText("RoNIN Mobile");
        titleText.setTextSize(20);
        titleText.setTypeface(null, android.graphics.Typeface.BOLD);
        titleText.setTextColor(0xFF333333);
        RelativeLayout.LayoutParams titleParams = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.addRule(RelativeLayout.CENTER_VERTICAL);
        titleBar.addView(titleText, titleParams);

        ImageButton btnInfo = new ImageButton(this);
        btnInfo.setImageResource(R.drawable.ic_info);
        btnInfo.setBackgroundColor(0x00000000); // Transparent
        btnInfo.setColorFilter(0xFF666666);
        btnInfo.setOnClickListener(v -> showInfoDialog());
        RelativeLayout.LayoutParams infoParams = new RelativeLayout.LayoutParams(
                (int)(32 * getResources().getDisplayMetrics().density),
                (int)(32 * getResources().getDisplayMetrics().density));
        infoParams.addRule(RelativeLayout.ALIGN_PARENT_END);
        infoParams.addRule(RelativeLayout.CENTER_VERTICAL);
        titleBar.addView(btnInfo, infoParams);

        vertical.addView(titleBar);

        // DEBUG VIEW
        debugStatusView = new TextView(this);
        debugStatusView.setText("Initializing...");
        debugStatusView.setTextSize(12);
        debugStatusView.setTextColor(0xFFFF0000); // Red for visibility
        debugStatusView.setPadding(32, 10, 32, 10);
        debugStatusView.setBackgroundColor(0xFFE0E0E0);
        vertical.addView(debugStatusView);

        // 2. Trajectory View (Top window, takes remaining space)
        // Container for trajectory to add margins/card effect
        FrameLayout trajContainer = new FrameLayout(this);
        trajContainer.setBackgroundColor(0xFFFFFFFF);
        android.widget.LinearLayout.LayoutParams trajParams = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0, 5f); // Weight 5 (Reduced from 7)
        trajParams.setMargins(16, 16, 16, 8);
        trajContainer.setLayoutParams(trajParams);
        trajContainer.setElevation(4f);

        trajectoryView = new TrajectoryView(this, null);
        trajContainer.addView(trajectoryView);

        // Focus button overlay inside trajectory container (bottom-left)
        ImageButton btnFocus = new ImageButton(this);
        btnFocus.setImageResource(R.drawable.ic_focus);
        btnFocus.setBackgroundColor(0x00000000); // Transparent background
        btnFocus.setColorFilter(0xFF333333);
        btnFocus.setOnClickListener(v -> {
            if (trajectoryView != null) trajectoryView.focusToFit();
        });
        FrameLayout.LayoutParams focusParams = new FrameLayout.LayoutParams(
                (int)(48 * getResources().getDisplayMetrics().density),
                (int)(48 * getResources().getDisplayMetrics().density));
        focusParams.gravity = Gravity.BOTTOM | Gravity.START;
        focusParams.setMargins(24, 24, 24, 24);
        trajContainer.addView(btnFocus, focusParams);

        // Start/Pause Button (Bottom Right of Trajectory View)
        btnStartPause = new ImageButton(this);
        updateButtonStyle(isPaused);
        btnStartPause.setOnClickListener(v -> togglePause());

        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(
                (int)(44 * getResources().getDisplayMetrics().density), // Reduced size by ~40% (72 -> 44)
                (int)(44 * getResources().getDisplayMetrics().density));
        fabParams.gravity = Gravity.BOTTOM | Gravity.END;
        fabParams.setMargins(24, 24, 24, 24);
        trajContainer.addView(btnStartPause, fabParams);

        vertical.addView(trajContainer);

        // 3. Velocity Chart Container (Bottom window)
        android.widget.LinearLayout chartContainer = new android.widget.LinearLayout(this);
        chartContainer.setOrientation(android.widget.LinearLayout.VERTICAL);
        chartContainer.setBackgroundColor(0xFFFFFFFF);
        android.widget.LinearLayout.LayoutParams chartContainerParams = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0, 5f); // Increased Weight to 5 (Half screen)
        chartContainerParams.setMargins(16, 8, 16, 16);
        chartContainer.setLayoutParams(chartContainerParams);
        chartContainer.setElevation(4f);
        chartContainer.setPadding(16, 16, 16, 16);

        // Velocity Chart
        velocityChartView = new VelocityChartView(this, null);
        android.widget.LinearLayout.LayoutParams chartParams = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        chartContainer.addView(velocityChartView, chartParams);
        
        // Velocity Legend
        chartContainer.addView(createLegend("Vel X", 0xFFFF0000, "Vel Y", 0xFF0000FF, null, 0));

        // Accel Chart
        accelChartView = new SensorChartView(this, null);
        chartContainer.addView(accelChartView, chartParams);
        
        // Accel Legend
        chartContainer.addView(createLegend("Acc X", 0xFFFF0000, "Acc Y", 0xFF00FF00, "Acc Z", 0xFF0000FF));

        // Gyro Chart
        gyroChartView = new SensorChartView(this, null);
        chartContainer.addView(gyroChartView, chartParams);

        // Gyro Legend
        chartContainer.addView(createLegend("Gyr X", 0xFFFF0000, "Gyr Y", 0xFF00FF00, "Gyr Z", 0xFF0000FF));

        vertical.addView(chartContainer);

        // Add vertical container to root
        root.addView(vertical);


        setContentView(root);

        // Initialize UI update handler for 0.5s refresh rate
        uiUpdateHandler = new Handler(Looper.getMainLooper());
        uiUpdateRunnable = new Runnable() {
            @Override
            public void run() {
                // Refresh trajectory view to update distance display
                if (trajectoryView != null && !isPaused) {
                    trajectoryView.invalidate();
                }
                
                // Update Debug Info
                StringBuilder sb = new StringBuilder();
                if (sensorManager != null) {
                    sb.append(sensorManager.getDebugInfo()).append("\n");
                } else {
                    sb.append("SensorManager: null\n");
                }
                // sb.append(lastResult); // Removed velocity info from debug view as requested
                
                if (roninModel == null) {
                    sb.append("Model: NULL");
                } else {
                    sb.append("Model: OK");
                }
                
                debugStatusView.setText(sb.toString());

                // Schedule next update
                uiUpdateHandler.postDelayed(this, 500); // 0.5 seconds
            }
        };
        // Start periodic updates
        uiUpdateHandler.post(uiUpdateRunnable);

        checkPermissionsAndStart();
    }

    private android.widget.LinearLayout createLegend(String t1, int c1, String t2, int c2, String t3, int c3) {
        android.widget.LinearLayout legend = new android.widget.LinearLayout(this);
        legend.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        legend.setGravity(Gravity.CENTER);
        legend.setPadding(0, 4, 0, 8); // Small padding

        addLegendItem(legend, t1, c1);
        
        android.view.View s1 = new android.view.View(this);
        s1.setLayoutParams(new android.widget.LinearLayout.LayoutParams(32, 1));
        legend.addView(s1);
        
        addLegendItem(legend, t2, c2);

        if (t3 != null) {
            android.view.View s2 = new android.view.View(this);
            s2.setLayoutParams(new android.widget.LinearLayout.LayoutParams(32, 1));
            legend.addView(s2);
            addLegendItem(legend, t3, c3);
        }
        return legend;
    }

    private void addLegendItem(android.widget.LinearLayout parent, String text, int color) {
        android.view.View dot = new android.view.View(this);
        int size = (int)(8 * getResources().getDisplayMetrics().density); // Smaller size
        android.widget.LinearLayout.LayoutParams dotParams = new android.widget.LinearLayout.LayoutParams(size, size);
        dotParams.gravity = Gravity.CENTER_VERTICAL;

        // Create a circular drawable programmatically
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        shape.setColor(color);

        dot.setBackground(shape);
        parent.addView(dot, dotParams);

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(12);
        label.setTextColor(0xFF666666);
        label.setPadding(16, 0, 0, 0);
        label.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(label);
    }

    private void showInfoDialog() {
        new AlertDialog.Builder(this)
                .setTitle("System Info")
                .setMessage(lastStatus + "\n\n" + lastResult)
                .setPositiveButton("OK", null)
                .show();
    }

    private void checkPermissionsAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.addCategory("android.intent.category.DEFAULT");
                    intent.setData(Uri.parse(String.format("package:%s", getPackageName())));
                    startActivityForResult(intent, 2296);
                } catch (Exception e) {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                    startActivityForResult(intent, 2296);
                }
                return;
            }
        }
        
        checkSensorPermissions();
    }
    
    private void checkSensorPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.HIGH_SAMPLING_RATE_SENSORS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.HIGH_SAMPLING_RATE_SENSORS},
                        PERMISSION_REQUEST_CODE);
                return;
            }
        }
        
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        PERMISSION_REQUEST_CODE);
                return;
            }
        }
        
        initModelAndSensors();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 2296) {
            checkSensorPermissions();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                checkSensorPermissions(); // Chain checks
            } else {
                Toast.makeText(this, "Permission denied.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void initModelAndSensors() {
        try {
            // 1. Load ONNX Model
            roninModel = new RoNINModelONNX(this, "ronin_mobilenet.onnx");
            lastStatus = "Model: Loaded\nSensors: Ready";

            // 2. Init Sensor Manager
            sensorManager = new SensorInputManager(this, inputData -> {
                if (!isPaused) {
                    runOnUiThread(() -> performInference(inputData));
                }
            });
            
            sensorManager.setDataLogCallback((timestampNs, gyro, accel) -> {
                if (dataLogger != null && !isPaused) {
                    try {
                        String line = String.format(Locale.US, "%d,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f\n",
                            timestampNs,
                            accel[0], accel[1], accel[2],
                            gyro[0], gyro[1], gyro[2],
                            currentVelX, currentVelY,
                            currentPosX, currentPosY
                        );
                        dataLogger.write(line);
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            });
            
            sensorManager.setRawDataCallback((accel, gyro) -> {
                if (!isPaused) {
                    runOnUiThread(() -> {
                        if (accelChartView != null) accelChartView.push(accel[0], accel[1], accel[2]);
                        if (gyroChartView != null) gyroChartView.push(gyro[0], gyro[1], gyro[2]);
                    });
                }
            });

            // Don't start sensors yet, wait for user to press Play
            // sensorManager.start();

        } catch (Exception e) {
            Log.e(TAG, "Initialization Error", e);
            lastStatus = "Error: " + e.getMessage();
        }
    }

    private void togglePause() {
        isPaused = !isPaused;
        updateButtonStyle(isPaused);

        if (isPaused) {
            // Stop Logging
            if (dataLogger != null) {
                try {
                    dataLogger.flush();
                    dataLogger.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
                dataLogger = null;
            }

            if (sensorManager != null) sensorManager.stop();
            Toast.makeText(this, "Paused & Saved", Toast.LENGTH_SHORT).show();
            lastStatus = "Status: Paused";
        } else {
            // Start Logging
            try {
                File dir = new File(Environment.getExternalStorageDirectory(), "RoNIN_Mobile");
                if (!dir.exists()) dir.mkdirs();

                String filename = "Data_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".csv";
                File file = new File(dir, filename);

                dataLogger = new BufferedWriter(new FileWriter(file));
                // Header: Timestamp, Accel(XYZ), Gyro(XYZ), Vel(XY), Pos(XY)
                dataLogger.write("Timestamp,AccelX,AccelY,AccelZ,GyroX,GyroY,GyroZ,VelX,VelY,PosX,PosY\n");

                // Reset State
                currentVelX = 0; currentVelY = 0;
                currentPosX = 0; currentPosY = 0;
                if (trajectoryView != null) trajectoryView.reset();

                Toast.makeText(this, "Started Logging: " + filename, Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
                Log.e(TAG, "File Error", e);
                Toast.makeText(this, "File Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }

            if (sensorManager != null) sensorManager.start();
            lastStatus = "Status: Running";
        }
    }

    private void updateButtonStyle(boolean isPausedState) {
        // Remove background as requested - transparent background
        btnStartPause.setBackground(null);
        btnStartPause.setElevation(0f);

        // If paused, show Play icon. If running, show Pause icon.
        if (isPausedState) {
            btnStartPause.setImageResource(R.drawable.ic_play);
            // Slightly offset play icon to center it visually
            btnStartPause.setPadding(12, 0, 0, 0);
        } else {
            btnStartPause.setImageResource(R.drawable.ic_pause);
            btnStartPause.setPadding(0, 0, 0, 0);
        }
        btnStartPause.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        // Icon color
        btnStartPause.setColorFilter(0xFFFA2D48); // Apple Music Red-ish Pink
    }

    private void performInference(float[][][] inputData) {
        if (roninModel == null || isPaused) return;

        try {
            long startTime = System.currentTimeMillis();
            float[][] result = roninModel.predict(inputData);
            long duration = System.currentTimeMillis() - startTime;

            float vx = result[0][0];
            float vy = result[0][1];

            // Update tracking for logger
            currentVelX = vx;
            currentVelY = vy;
            // Integrate (dt=0.1s)
            currentPosX += vx * 0.1f;
            currentPosY += vy * 0.1f;

            // Store for info dialog
            lastResult = String.format("Vel X: %.3f\nVel Y: %.3f\nInference: %d ms",
                    vx, vy, duration);

            // Update Trajectory (dt = 0.1s because stride=20 @ 200Hz)
            if (trajectoryView != null) {
                trajectoryView.updateTrajectory(vx, vy, 0.1f);
            }
            if (velocityChartView != null) {
                velocityChartView.push(vx, vy);
            }

        } catch (Exception e) {
            Log.e(TAG, "Inference Error", e);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // Release WakeLock
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }

        // Stop periodic UI updates
        if (uiUpdateHandler != null && uiUpdateRunnable != null) {
            uiUpdateHandler.removeCallbacks(uiUpdateRunnable);
        }

        if (sensorManager != null) sensorManager.stop();
        if (roninModel != null) {
            try {
                roninModel.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}
