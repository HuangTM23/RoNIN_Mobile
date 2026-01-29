package com.example.roninnav;

import android.content.Context;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;

public class RoNINModelONNX {
    private OrtEnvironment env;
    private OrtSession session;

    public RoNINModelONNX(Context context, String modelName) throws IOException, OrtException {
        // Initialize ONNX Runtime environment
        env = OrtEnvironment.getEnvironment();
        
        // Load model from assets
        byte[] modelArray = readAssetFile(context, modelName);
        
        // Create session
        session = env.createSession(modelArray, new OrtSession.SessionOptions());
    }

    private byte[] readAssetFile(Context context, String fileName) throws IOException {
        try (InputStream inputStream = context.getAssets().open(fileName);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            int nRead;
            byte[] data = new byte[1024];
            while ((nRead = inputStream.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
            return buffer.toByteArray();
        }
    }

    /**
     * Run inference
     * Input shape expected: [1, 6, 200]
     * @param inputData Batch size 1, 6 channels (Gyro+Accel), 200 sequence length
     * @return float[1][2] -> {Velocity_X, Velocity_Y}
     */
    public float[][] predict(float[][][] inputData) throws OrtException {
        if (inputData.length != 1 || inputData[0].length != 6 || inputData[0][0].length != 200) {
            throw new IllegalArgumentException("Input data must be [1][6][200]");
        }

        // Flatten inputData [1][6][200] to FloatBuffer for OnnxTensor
        // Total elements = 1 * 6 * 200 = 1200
        FloatBuffer buffer = FloatBuffer.allocate(1 * 6 * 200);
        for (int i = 0; i < 1; i++) {
            for (int j = 0; j < 6; j++) {
                buffer.put(inputData[i][j]);
            }
        }
        buffer.rewind();
        
        // Create Tensor. Shape [1, 6, 200]
        long[] shape = new long[]{1, 6, 200};
        OnnxTensor inputTensor = OnnxTensor.createTensor(env, buffer, shape);
        
        // Get input name (assuming single input)
        String inputName = session.getInputNames().iterator().next();
        
        // Run inference
        OrtSession.Result result = session.run(Collections.singletonMap(inputName, inputTensor));
        
        // Get output (assuming single output)
        // Usually PyTorch RoNIN output is [N, 2] -> [1, 2]
        // result.get(0).getValue() returns the multidimensional primitive array.
        float[][] output = (float[][]) result.get(0).getValue();
        
        result.close();
        inputTensor.close();
        
        return output;
    }

    public void close() throws OrtException {
        if (session != null) session.close();
        if (env != null) env.close();
    }
}
