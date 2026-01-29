# RoNIN Mobile - 神经网络惯性导航系统

完整的深度学习惯性导航解决方案，包含 PyTorch 模型训练、导出和 Android 移动端部署。

## 项目结构

```
RoNIN-Mobile/
├── ronin/                    # Python 训练与导出
│   ├── source/              # 训练源代码
│   ├── data/                # 数据集 (需单独下载)
│   ├── export_onnx.py       # 模型导出
│   └── README.md            # 详细文档
├── android/                  # Android 应用
│   ├── app/                 # 主应用代码
│   └── README.md            # Android 文档
└── README.md                # 本文件
```

## 快速开始

### 1. 模型训练 (Python)

```bash
cd ronin
pip install -r requirements.txt
python source/ronin_mobilenet.py --mode train \
    --train_list lists/list_train.txt \
    --val_list lists/list_val.txt \
    --root_dir data \
    --out_dir output/my_model
```

### 2. 模型导出

```bash
python export_onnx.py \
    --model_path output/my_model/checkpoints/checkpoint_latest.pt \
    --output ronin_mobilenet.onnx
```

### 3. Android 部署

将 `ronin_mobilenet.onnx` 复制到 `android/app/src/main/assets/`，然后用 Android Studio 打开 `android/` 文件夹。

## 文档

- [训练文档](ronin/README.md) - 详细训练指南
- [Android 文档](android/README.md) - 移动端部署指南

## 引用

```bibtex
@inproceedings{herath2020ronin,
  title={RoNIN: Robust Neural Inertial Navigation in the Wild},
  author={Herath, Sachini and Yan, Hang and Furukawa, Yasutaka},
  booktitle={ICRA},
  year={2020}
}
```
