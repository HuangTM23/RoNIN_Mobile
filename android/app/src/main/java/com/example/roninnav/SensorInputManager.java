package com.example.roninnav;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Log;

import java.util.LinkedList;

public class SensorInputManager implements SensorEventListener {
    private static final String TAG = "SensorInputManager";
    private final SensorManager sensorManager;
    private final Callback callback;

    // Sensors
    private Sensor mAccel;
    private Sensor mGyro;
    private Sensor mRotation;

    // Resampling Configuration
    private static final int TARGET_FREQ_HZ = 200;
    private static final long TARGET_INTERVAL_NS = 1_000_000_000L / TARGET_FREQ_HZ; // 5,000,000 ns = 5ms

    // Data Buffers (Latest values)
    private final float[] currentAccel = new float[3]; // Body frame
    private final float[] currentGyro = new float[3];  // Body frame
    private final float[] rotationMatrix = new float[9]; // 3x3 Matrix

    // Timing
    private long nextSampleTimeNs = 0;
    private boolean isFirstSample = true;

    // Sliding Window: [200][6]
    private final LinkedList<float[]> slidingWindow = new LinkedList<>();
    private static final int WINDOW_SIZE = 200;
    
    // Inference Stride (Control CPU load)
    private static final int STRIDE = 20; // 20 frames * 5ms = 100ms
    private int newFramesCount = 0;

    private boolean isRunning = false;
    private RawDataCallback rawDataCallback;
    private int uiSkipCounter = 0;

    public interface Callback {
        void onBatchReady(float[][][] inputData);
    }
    
    public interface RawDataCallback {
        void onRawData(float[] accel, float[] gyro);
    }

    public interface DataLogCallback {
        void onDataLog(long timestampNs, float[] gyro, float[] accel);
    }
    
    private DataLogCallback dataLogCallback;

    public void setDataLogCallback(DataLogCallback cb) {
        this.dataLogCallback = cb;
    }
    
    public void setRawDataCallback(RawDataCallback cb) {
        this.rawDataCallback = cb;
    }

    public SensorInputManager(Context context, Callback callback) {
        this.sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.callback = callback;

        mAccel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        mGyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        
        // Use GAME_ROTATION_VECTOR (No Magnetometer, references start orientation)
        mRotation = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (mRotation == null) {
            // Fallback to standard Rotation Vector (Magnetometer based)
            mRotation = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        }
        
        // Initialize Identity Matrix
        rotationMatrix[0] = 1; rotationMatrix[4] = 1; rotationMatrix[8] = 1;
    }
    
    // Debug Counters
    private long accelCount = 0;
    private long gyroCount = 0;
    private long rotCount = 0;
    private long generatedFramesCount = 0;

    public String getDebugInfo() {
        String status = "Sensors: ";
        status += (mAccel != null ? "A=" + accelCount : "A=NULL") + " ";
        status += (mGyro != null ? "G=" + gyroCount : "G=NULL") + " ";
        status += (mRotation != null ? "R=" + rotCount : "R=NULL");
        status += "\nFrames: " + generatedFramesCount;
        return status;
    }

    public void start() {
        if (isRunning) return;
        
        // Use SENSOR_DELAY_FASTEST to get highest possible frequency, 
        // then we software-downsample to 200Hz.
        if (mAccel != null) sensorManager.registerListener(this, mAccel, SensorManager.SENSOR_DELAY_FASTEST);
        if (mGyro != null) sensorManager.registerListener(this, mGyro, SensorManager.SENSOR_DELAY_FASTEST);
        if (mRotation != null) sensorManager.registerListener(this, mRotation, SensorManager.SENSOR_DELAY_FASTEST);
        
        isRunning = true;
        isFirstSample = true;
        slidingWindow.clear();
        Log.d(TAG, "Sensors started (Target: " + TARGET_FREQ_HZ + "Hz)");
    }

    public void stop() {
        if (!isRunning) return;
        sensorManager.unregisterListener(this);
        isRunning = false;
        Log.d(TAG, "Sensors stopped");
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!isRunning) return;

        // 1. Update latest values
        switch (event.sensor.getType()) {
            case Sensor.TYPE_ACCELEROMETER:
                accelCount++;
                System.arraycopy(event.values, 0, currentAccel, 0, 3);
                break;
            case Sensor.TYPE_GAME_ROTATION_VECTOR:
                rotCount++;
                // Convert Quaternion to Rotation Matrix
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
                break;
            case Sensor.TYPE_ROTATION_VECTOR:
                rotCount++;
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
                break;
            case Sensor.TYPE_GYROSCOPE:
                gyroCount++;
                System.arraycopy(event.values, 0, currentGyro, 0, 3);
                break;
        }

        // Send raw data to UI (Throttled to ~20Hz)
        if (rawDataCallback != null && uiSkipCounter++ % 10 == 0) {
            // Pass copies to avoid race conditions if possible, or just pass ref (View copies it)
            // Passing current array ref is risky if thread modifies it, but for visualization it might be acceptable glitched frame.
            // Better: copy.
            float[] a = new float[3]; System.arraycopy(currentAccel, 0, a, 0, 3);
            float[] g = new float[3]; System.arraycopy(currentGyro, 0, g, 0, 3);
            rawDataCallback.onRawData(a, g);
        }

        // 2. Resampling Logic (Fixed Rate Loop)
        // Initialize clock on first event
        if (isFirstSample) {
            nextSampleTimeNs = event.timestamp;
            isFirstSample = false;
        }

        // While the sensor timeline has passed our target sample time, generate frames.
        // This handles cases where sensor is faster (loop runs once every few events) 
        // or slightly slower/bursty (loop runs multiple times to catch up).
        while (event.timestamp >= nextSampleTimeNs) {
            processFixedRateFrame();
            nextSampleTimeNs += TARGET_INTERVAL_NS;
        }
    }

    /**
     * Called exactly every 5ms (virtual time).
     * Uses the LATEST available sensor data (Sample-and-Hold).
     */
    private void processFixedRateFrame() {
        // 1. Rotate Accel to Global Frame
        float[] globalAccel = new float[3];
        // v_global = R * v_body
        globalAccel[0] = rotationMatrix[0]*currentAccel[0] + rotationMatrix[1]*currentAccel[1] + rotationMatrix[2]*currentAccel[2];
        globalAccel[1] = rotationMatrix[3]*currentAccel[0] + rotationMatrix[4]*currentAccel[1] + rotationMatrix[5]*currentAccel[2];
        globalAccel[2] = rotationMatrix[6]*currentAccel[0] + rotationMatrix[7]*currentAccel[1] + rotationMatrix[8]*currentAccel[2];

        // 2. Rotate Gyro to Global Frame
        float[] globalGyro = new float[3];
        globalGyro[0] = rotationMatrix[0]*currentGyro[0] + rotationMatrix[1]*currentGyro[1] + rotationMatrix[2]*currentGyro[2];
        globalGyro[1] = rotationMatrix[3]*currentGyro[0] + rotationMatrix[4]*currentGyro[1] + rotationMatrix[5]*currentGyro[2];
        globalGyro[2] = rotationMatrix[6]*currentGyro[0] + rotationMatrix[7]*currentGyro[1] + rotationMatrix[8]*currentGyro[2];

        // 3. Combine: [Gyro_Global(3), Accel_Global(3)]
        float[] frame = new float[6];
        frame[0] = globalGyro[0];
        frame[1] = globalGyro[1];
        frame[2] = globalGyro[2];
        frame[3] = globalAccel[0];
        frame[4] = globalAccel[1];
        frame[5] = globalAccel[2];

        generatedFramesCount++;

        if (dataLogCallback != null) {
            dataLogCallback.onDataLog(nextSampleTimeNs, globalGyro, globalAccel);
        }

        // 4. Update Window
        synchronized (slidingWindow) {
            slidingWindow.addLast(frame);
            if (slidingWindow.size() > WINDOW_SIZE) {
                slidingWindow.removeFirst();
            }
            
            // Only trigger inference every STRIDE frames (100ms)
            // Ensure we have a full window before predicting
            if (slidingWindow.size() == WINDOW_SIZE) {
                newFramesCount++;
                if (newFramesCount >= STRIDE) {
                    newFramesCount = 0;
                    
                    // Trigger inference
                    float[][][] inputBatch = new float[1][6][WINDOW_SIZE];
                    int t = 0;
                    for (float[] f : slidingWindow) {
                        for (int c = 0; c < 6; c++) {
                            inputBatch[0][c][t] = f[c];
                        }
                        t++;
                    }
                    callback.onBatchReady(inputBatch);
                }
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op
    }
}
