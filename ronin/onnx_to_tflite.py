import onnx
from onnx_tf.backend import prepare
import tensorflow as tf
import argparse

def convert(onnx_path, tflite_path):
    # 1. Load ONNX model
    print("Loading ONNX model...")
    onnx_model = onnx.load(onnx_path)
    
    # 2. Convert to TF Rep
    print("Converting to TensorFlow representation...")
    tf_rep = prepare(onnx_model)
    
    # 3. Export to TF SavedModel (intermediate)
    tf_path = onnx_path.replace('.onnx', '_tf')
    tf_rep.export_graph(tf_path)
    
    # 4. Convert to TFLite
    print("Converting to TFLite...")
    converter = tf.lite.TFLiteConverter.from_saved_model(tf_path)
    
    # Optional: Enable optimizations
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    
    tflite_model = converter.convert()
    
    # 5. Save
    with open(tflite_path, 'wb') as f:
        f.write(tflite_model)
        
    print(f"Success! Model saved to {tflite_path}")

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--onnx_path', type=str, required=True)
    parser.add_argument('--output', type=str, default='ronin_mobilenet.tflite')
    args = parser.parse_args()
    
    convert(args.onnx_path, args.output)
