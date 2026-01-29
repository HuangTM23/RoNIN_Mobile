# RoNIN: Robust Neural Inertial Navigation

基于深度学习的智能手机惯性导航系统，使用 MobileNetV3 实现轻量级实时速度估计。

> **论文**: [RoNIN: Robust Neural Inertial Navigation in the Wild](https://ieeexplore.ieee.org/abstract/document/9196860) (ICRA 2020)  
> **原始项目**: http://ronin.cs.sfu.ca/

---

## 项目概述

本项目通过智能手机的 IMU 传感器（陀螺仪 + 加速度计）数据，使用深度学习模型预测设备的全局 2D 速度，进而积分得到运动轨迹。

### 核心特性

- **轻量级模型**: MobileNetV3-Small (1D)，仅 1.6M 参数
- **实时推理**: 支持移动端部署 (ONNX/TFLite)
- **端到端训练**: 完整的数据加载、训练、评估流程
- **多平台支持**: PyTorch 训练 → ONNX → TFLite → Android

### 模型架构

```
输入: (Batch, 6, 200)  ← 1秒窗口 @ 200Hz
       ├── 全局陀螺仪 (3通道)
       └── 全局加速度 (3通道)
           ↓
    MobileNetV3-Small (1D)
       ├── 11个 Bottleneck 块
       ├── SE 注意力模块
       └── HSwish 激活函数
           ↓
输出: (Batch, 2)  ← 全局速度 {vx, vy}
```

---

## 项目结构

```
ronin/
├── source/                      # 核心源代码
│   ├── ronin_mobilenet.py      # 主训练/测试脚本 ⭐
│   ├── model_mobilenet1d.py    # MobileNetV3 (1D) 模型定义
│   ├── data_glob_speed.py      # 数据加载器
│   ├── data_utils.py           # 数据工具函数
│   ├── transformations.py      # 数据增强
│   └── metric.py               # 评估指标 (ATE/RTE)
├── data/                        # 数据集 (154个序列, ~19GB)
│   ├── a000_1/                 # 单个序列
│   │   ├── data.hdf5           # 传感器数据
│   │   └── info.json           # 元数据
│   └── ...
├── lists/                       # 数据划分列表
│   ├── list_train.txt          # 72个训练序列
│   ├── list_val.txt            # 16个验证序列
│   ├── list_test_seen.txt      # 32个已见用户测试
│   └── list_test_unseen.txt    # 32个未见用户测试
├── output/                      # 训练输出
│   └── mobilenet_final/        # 最佳模型
│       ├── checkpoints/        # 模型检查点
│       └── logs/               # TensorBoard日志
├── export_onnx.py              # 导出 ONNX 模型
├── onnx_to_tflite.py           # 转换为 TFLite
├── android_RoNINModel.java     # Android 推理示例
└── README.md                   # 本文件
```

---

## 快速开始

### 环境要求

```bash
# Python 3.8+
pip install -r requirements.txt
```

**依赖列表**: numpy, scipy, pandas, h5py, numpy-quaternion, matplotlib, torch, torchvision, tensorboardX, numba, plyfile, tqdm, scikit-learn

### 数据准备

数据集已包含在 `data/` 目录中，包含 154 个采集序列：
- **训练集**: 72 个序列
- **验证集**: 16 个序列  
- **测试集**: 64 个序列 (已见用户 32 + 未见用户 32)

每个序列包含：
- `data.hdf5`: 同步的 IMU 数据和真值轨迹
- `info.json`: 设备信息、校准参数、姿态源选择

---

## 训练

### 基础训练

```bash
cd ronin

python source/ronin_mobilenet.py \
    --mode train \
    --train_list lists/list_train.txt \
    --val_list lists/list_val.txt \
    --root_dir data \
    --out_dir output/my_model \
    --arch mobilenet_small \
    --window_size 200 \
    --step_size 10 \
    --batch_size 4096 \
    --lr 0.0001 \
    --epochs 300
```

### 关键参数说明

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `window_size` | 200 | 输入时间窗口 (1秒 @ 200Hz) |
| `step_size` | 10 | 滑动步长 (50ms) |
| `batch_size` | 4096 | 训练批次大小 |
| `lr` | 1e-4 | Adam 学习率 |
| `arch` | mobilenet_small | 模型架构 |

### 训练优化特性

- **梯度累积**: 实际 batch=1024，累积4步达到有效 batch=4096
- **混合精度 (AMP)**: 自动混合精度训练，加速 2-3x
- **数据缓存**: 自动缓存预处理后的数据，加速后续训练
- **验证保存**: 仅保存验证损失最低的模型

### 断点续训

```bash
python source/ronin_mobilenet.py \
    --mode train \
    --train_list lists/list_train.txt \
    --val_list lists/list_val.txt \
    --root_dir data \
    --out_dir output/my_model \
    --continue_from output/my_model/checkpoints/checkpoint_latest.pt \
    --epochs 500
```

### 监控训练

```bash
# 启动 TensorBoard
tensorboard --logdir=output/my_model/logs

# 访问 http://localhost:6006
```

---

## 测试与评估

### 测试单个序列

```bash
python source/ronin_mobilenet.py \
    --mode test \
    --test_path data/a000_1 \
    --model_path output/mobilenet_final/checkpoints/checkpoint_latest.pt \
    --arch mobilenet_small \
    --window_size 200 \
    --out_dir output/test_result \
    --show_plot
```

### 测试列表

```bash
python source/ronin_mobilenet.py \
    --mode test \
    --test_list lists/list_test_seen.txt \
    --root_dir data \
    --model_path output/mobilenet_final/checkpoints/checkpoint_latest.pt \
    --arch mobilenet_small \
    --out_dir output/test_seen
```

### 评估指标

- **ATE** (Absolute Trajectory Error): 绝对轨迹误差 (RMSE)
- **RTE** (Relative Trajectory Error): 相对轨迹误差 (漂移率)

---

## 模型导出与部署

### 导出 ONNX

```bash
python export_onnx.py \
    --model_path output/mobilenet_final/checkpoints/checkpoint_latest.pt \
    --output ronin_mobilenet.onnx
```

**输入**: `(batch_size, 6, 200)` - 6通道(陀螺仪3+加速度3)，200时间步  
**输出**: `(batch_size, 2)` - vx, vy 全局速度

### 转换为 TFLite

```bash
python onnx_to_tflite.py \
    --onnx_path ronin_mobilenet.onnx \
    --output ronin_mobilenet.tflite
```

### Android 部署

参考 `android_RoNINModel.java`：

```java
// 初始化
RoNINModel model = new RoNINModel(context, "ronin_mobilenet.tflite");

// 推理
float[][][] input = new float[1][6][200];  // 1秒 IMU 数据
float[][] output = model.predict(input);   // {vx, vy}
```

---

## 数据加载流程

```
原始数据 (HDF5)
    ├── synced/gyro_uncalib  (N, 3)  原始陀螺仪
    ├── synced/acce          (N, 3)  原始加速度
    ├── synced/game_rv       (N, 4)  游戏旋转矢量
    └── pose/tango_pos       (N, 3)  真值位置
            ↓
    校准与坐标转换 (GlobSpeedSequence)
            ↓
全局特征
    ├── features: [glob_gyro, glob_acce]  (N, 6)
    └── targets: glob_v (N, 2)  全局速度真值
            ↓
    滑动窗口采样 (StridedSequenceDataset)
    window_size=200, step_size=10
            ↓
训练样本: (feature[6,200], target[2])
```

---

## 预训练模型

已提供训练好的模型：

```bash
output/mobilenet_final/
├── checkpoints/
│   └── checkpoint_latest.pt    # 最佳模型 (~19MB)
└── config.json                 # 训练配置
```

**模型性能** (在验证集上):
- 参数量: 1,611,562
- 训练周期: 300 epochs
- 验证损失: ~0.15 (MSE)

---

## 引用

```bibtex
@inproceedings{herath2020ronin,
  title={RoNIN: Robust Neural Inertial Navigation in the Wild: Benchmark, Evaluations, \& New Methods},
  author={Herath, Sachini and Yan, Hang and Furukawa, Yasutaka},
  booktitle={2020 IEEE International Conference on Robotics and Automation (ICRA)},
  pages={3146--3152},
  year={2020},
  organization={IEEE}
}
```

---

## 许可证

本项目基于原 RoNIN 项目修改，遵循原项目许可证。
