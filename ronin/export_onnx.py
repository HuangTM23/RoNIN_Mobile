import torch
import torch.onnx
from source.model_mobilenet1d import MobileNetV3Small
import argparse
import os

def export_to_onnx(model_path, output_path, batch_size=1, window_size=200):
    # 1. Initialize model
    model = MobileNetV3Small(num_inputs=6, num_outputs=2)
    
    # 2. Load weights
    checkpoint = torch.load(model_path, map_location='cpu')
    if 'model_state_dict' in checkpoint:
        state_dict = checkpoint['model_state_dict']
    else:
        state_dict = checkpoint
        
    model.load_state_dict(state_dict)
    model.eval()
    
    # 3. Create dummy input
    # Shape: (Batch_Size, Channels, Sequence_Length) -> (1, 6, 200)
    dummy_input = torch.randn(batch_size, 6, window_size, requires_grad=True)
    
    # 4. Export
    torch.onnx.export(model,               # model being run
                      dummy_input,         # model input (or a tuple for multiple inputs)
                      output_path,         # where to save the model (can be a file or file-like object)
                      export_params=True,  # store the trained parameter weights inside the model file
                      opset_version=11,    # the ONNX version to export the model to
                      do_constant_folding=True,  # whether to execute constant folding for optimization
                      input_names = ['input'],   # the model's input names
                      output_names = ['output'], # the model's output names
                      dynamic_axes={'input' : {0 : 'batch_size'},    # variable length axes
                                    'output' : {0 : 'batch_size'}})
    
    print(f"Model exported successfully to {output_path}")
    print(f"Input shape: {dummy_input.shape}")

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--model_path', type=str, required=True, help='Path to .pt checkpoint')
    parser.add_argument('--output', type=str, default='ronin_mobilenet.onnx')
    args = parser.parse_args()
    
    export_to_onnx(args.model_path, args.output)
