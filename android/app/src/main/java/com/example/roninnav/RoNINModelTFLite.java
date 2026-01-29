package com.example.roninnav;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import org.tensorflow.lite.Interpreter;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.HashMap;
import java.util.Map;

public class RoNINModelTFLite {
    private Interpreter tflite;
    
    // Config
    private static final int WINDOW_SIZE = 200;
    private static final int INPUT_CHANNELS = 6; // Gyro(3) + Accel(3)
    private static final int OUTPUT_DIM = 2; // Vel X, Vel Y

    public RoNINModelTFLite(Context context, String modelPath) throws IOException {
        tflite = new Interpreter(loadModelFile(context, modelPath));
    }

    private MappedByteBuffer loadModelFile(Context context, String modelPath) throws IOException {
        AssetFileDescriptor fileDescriptor = context.getAssets().openFd(modelPath);
        FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor());
        FileChannel fileChannel = inputStream.getChannel();
        long startOffset = fileDescriptor.getStartOffset();
        long declaredLength = fileDescriptor.getDeclaredLength();
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength);
    }

    /**
     * Run inference
     * @param inputData: float[1][6][200]
     *                 Batch size 1, 6 channels, 200 sequence length
     *                 Order: Gyro X, Y, Z, Accel X, Y, Z (global frame)
     * @return float[1][2] -> {Velocity_X, Velocity_Y}
     */
    public float[][] predict(float[][][] inputData) {
        float[][] outputData = new float[1][OUTPUT_DIM];
        
        // TFLite input shape: [1, 6, 200]
        // If your exported model expects [1, 200, 6], you might need to transpose data here.
        // Based on our PyTorch model, it is [N, C, L] -> [1, 6, 200].
        
        tflite.run(inputData, outputData);
        return outputData;
    }
    
    public void close() {
        if (tflite != null) {
            tflite.close();
            tflite = null;
        }
    }
}
