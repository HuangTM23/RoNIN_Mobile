# RoNIN Mobile - 神经网络惯性导航系统

完整的深度学习惯性导航解决方案，包含 PyTorch 模型训练、ONNX 导出和 Android 移动端实时部署。

> **论文**: [RoNIN: Robust Neural Inertial Navigation in the Wild](https://ieeexplore.ieee.org/abstract/document/9196860) (ICRA 2020)

---

## 项目结构

```
RoNIN-Mobile/
├── ronin/                    # Python 训练与导出
│   ├── source/              # 训练源代码
│   ├── export_onnx.py       # 模型导出脚本
│   └── README.md            # 训练文档
├── android/                  # Android 应用
│   ├── app/src/main/        # 应用源码
│   │   ├── java/           # Java 代码
│   │   └── assets/         # 模型文件存放处
│   └── README.md            # Android 文档
└── README.md                # 本文件
```

---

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

### 2. 导出 ONNX 模型

```bash
python export_onnx.py \
    --model_path output/my_model/checkpoints/checkpoint_latest.pt \
    --output ronin_mobilenet.onnx
```

### 3. Android 部署

```bash
# 将 ONNX 模型复制到 Android 项目
mkdir -p android/app/src/main/assets/
cp ronin_mobilenet.onnx android/app/src/main/assets/

# 用 Android Studio 打开 android/ 文件夹并运行
```

---

## Android 模型加载详解

### 模型文件放置

将导出的 ONNX 模型放入 Android 项目的 assets 目录：

```
android/app/src/main/assets/
└── ronin_mobilenet.onnx          # 模型文件 (~6MB)
```

### 模型加载代码

在 `MainActivity.java` 中初始化模型：

```java
// 1. 加载 ONNX 模型 (在 onCreate 中调用)
try {
    RoNINModelONNX roninModel = new RoNINModelONNX(this, "ronin_mobilenet.onnx");
} catch (Exception e) {
    Log.e("RoNIN", "模型加载失败", e);
}
```

### 模型推理流程

完整的推理流程分为三个步骤：

#### 步骤 1: 传感器数据采集 (`SensorInputManager.java`)

```java
// 初始化传感器管理器
SensorInputManager sensorManager = new SensorInputManager(this, inputData -> {
    // 当采集满 200 帧 (1秒) 时触发回调
    runOnUiThread(() -> performInference(inputData));
});

// 开始采集
sensorManager.start();
```

传感器数据处理流程：
1. **采集频率**: 200Hz (每 5ms 一帧)
2. **坐标转换**: 使用 `GameRotationVector` 将传感器数据从设备坐标系转换到全局坐标系
3. **滑动窗口**: 维护 200 帧的滑动窗口 (1秒数据)
4. **推理触发**: 每累积 20 帧 (100ms) 触发一次推理

输入数据格式：
```java
float[][][] inputData = new float[1][6][200];
// 维度 0: Batch size = 1
// 维度 1: 通道 (0-2: 全局陀螺仪, 3-5: 全局加速度)
// 维度 2: 时间序列 (200 帧 = 1秒)
```

#### 步骤 2: 模型推理 (`RoNINModelONNX.java`)

```java
/**
 * 执行推理
 * @param inputData 形状为 [1][6][200] 的输入数组
 * @return float[1][2] - {Velocity_X, Velocity_Y}
 */
public float[][] predict(float[][][] inputData) throws OrtException {
    // 1. 验证输入形状
    if (inputData.length != 1 || inputData[0].length != 6 || inputData[0][0].length != 200) {
        throw new IllegalArgumentException("Input data must be [1][6][200]");
    }

    // 2. 将 Java 数组转换为 ONNX Tensor
    FloatBuffer buffer = FloatBuffer.allocate(1 * 6 * 200);
    for (int i = 0; i < 1; i++) {
        for (int j = 0; j < 6; j++) {
            buffer.put(inputData[i][j]);
        }
    }
    buffer.rewind();
    
    // 3. 创建输入 Tensor，形状 [1, 6, 200]
    long[] shape = new long[]{1, 6, 200};
    OnnxTensor inputTensor = OnnxTensor.createTensor(env, buffer, shape);
    
    // 4. 获取输入节点名称并运行推理
    String inputName = session.getInputNames().iterator().next();
    OrtSession.Result result = session.run(
        Collections.singletonMap(inputName, inputTensor)
    );
    
    // 5. 获取输出结果 [1][2]
    float[][] output = (float[][]) result.get(0).getValue();
    
    // 6. 释放资源
    result.close();
    inputTensor.close();
    
    return output;  // [[vx, vy]]
}
```

#### 步骤 3: 结果处理与可视化 (`MainActivity.java`)

```java
private void performInference(float[][][] inputData) {
    if (roninModel == null || isPaused) return;

    try {
        // 1. 执行推理
        long startTime = System.currentTimeMillis();
        float[][] result = roninModel.predict(inputData);
        long duration = System.currentTimeMillis() - startTime;

        // 2. 解析输出
        float vx = result[0][0];  // X 方向速度 (m/s)
        float vy = result[0][1];  // Y 方向速度 (m/s)

        // 3. 积分计算位置 (dt = 0.1s，因为每 100ms 推理一次)
        currentPosX += vx * 0.1f;
        currentPosY += vy * 0.1f;

        // 4. 更新 UI
        trajectoryView.updateTrajectory(vx, vy, 0.1f);
        velocityChartView.push(vx, vy);

    } catch (Exception e) {
        Log.e(TAG, "推理错误", e);
    }
}
```

### 模型输入输出规范

| 属性 | 值 | 说明 |
|------|-----|------|
| **输入形状** | `[1, 6, 200]` | Batch=1, 通道=6, 时间步=200 |
| **输入通道** | 0-2: 陀螺仪 | 全局坐标系，单位 rad/s |
| | 3-5: 加速度 | 全局坐标系，单位 m/s² |
| **输出形状** | `[1, 2]` | Batch=1, 2D 速度 |
| **输出含义** | [0]: vx | X 方向速度，单位 m/s |
| | [1]: vy | Y 方向速度，单位 m/s |
| **采样率** | 200Hz | 输入数据频率 |
| **推理频率** | 10Hz | 每 100ms 推理一次 |

### 依赖配置

在 `app/build.gradle` 中添加 ONNX Runtime 依赖：

```gradle
dependencies {
    // ONNX Runtime for Android
    implementation 'com.microsoft.onnxruntime:onnxruntime-android:1.16.0'
    
    // 其他依赖...
    implementation 'androidx.appcompat:appcompat:1.6.1'
    implementation 'com.google.android.material:material:1.11.0'
}
```

### 自定义模型加载

如果需要加载不同的模型文件，修改 `MainActivity.java`：

```java
// 修改模型文件名
roninModel = new RoNINModelONNX(this, "your_custom_model.onnx");

// 或使用 TFLite 版本
roninModel = new RoNINModelTFLite(this, "your_model.tflite");
```

### 模型转换 (TFLite)

如果需要使用 TensorFlow Lite：

```bash
# Python 端转换为 TFLite
python onnx_to_tflite.py \
    --onnx_path ronin_mobilenet.onnx \
    --output ronin_mobilenet.tflite

# 放入 Android 项目
mkdir -p android/app/src/main/assets/
cp ronin_mobilenet.tflite android/app/src/main/assets/
```

---

## 完整工作流程

```
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│  传感器采集      │────▶│  数据预处理      │────▶│  模型推理        │
│  200Hz IMU      │     │  坐标系转换      │     │  ONNX Runtime   │
└─────────────────┘     └─────────────────┘     └─────────────────┘
                                                        │
                                                        ▼
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│  轨迹可视化      │◄────│  位置积分        │◄────│  速度输出        │
│  实时显示        │     │  vx, vy → x, y  │     │  [vx, vy]       │
└─────────────────┘     └─────────────────┘     └─────────────────┘
```

---

## 文档

- [训练文档](ronin/README.md) - 详细训练指南和数据加载说明
- [Android 文档](android/README.md) - 移动端部署和自定义修改

---

## 引用

```bibtex
@inproceedings{herath2020ronin,
  title={RoNIN: Robust Neural Inertial Navigation in the Wild},
  author={Herath, Sachini and Yan, Hang and Furukawa, Yasutaka},
  booktitle={ICRA},
  year={2020}
}
```
