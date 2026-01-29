# RoNIN Android 应用

基于 ONNX Runtime 的实时惯性导航 Android 应用。

## 功能特性

- **实时推理**: 使用 ONNX Runtime 在设备端进行神经网络推理
- **可视化界面**: 
  - 实时轨迹绘制
  - 速度曲线图
  - 传感器数据监控 (加速度/陀螺仪)
- **数据记录**: 导出 CSV 格式的传感器数据和估计结果
- **轻量级**: 针对 MobileNetV3 优化的推理引擎

## 项目结构

```
app/src/main/
├── java/com/example/roninnav/
│   ├── MainActivity.java           # 主界面
│   ├── RoNINModelONNX.java         # ONNX 模型推理
│   ├── RoNINModelTFLite.java       # TFLite 模型推理 (备用)
│   ├── SensorInputManager.java     # 传感器数据采集
│   ├── TrajectoryView.java         # 轨迹可视化
│   ├── VelocityChartView.java      # 速度图表
│   └── SensorChartView.java        # 传感器图表
├── assets/
│   └── ronin_mobilenet.onnx        # 神经网络模型 (需放置)
└── res/                            # 资源文件
```

## 环境要求

- Android Studio Arctic Fox 或更高版本
- Android SDK 24+ (Android 7.0)
- 设备支持 IMU 传感器 (加速度计 + 陀螺仪)

## 依赖

```gradle
dependencies {
    // ONNX Runtime
    implementation 'com.microsoft.onnxruntime:onnxruntime-android:1.16.0'
    
    // TensorFlow Lite (备用)
    implementation 'org.tensorflow:tensorflow-lite:2.14.0'
    
    // AndroidX
    implementation 'androidx.appcompat:appcompat:1.6.1'
    implementation 'com.google.android.material:material:1.11.0'
}
```

## 使用方法

### 1. 准备模型

将训练好的 ONNX 模型放入 assets 目录：

```bash
cp /path/to/ronin_mobilenet.onnx app/src/main/assets/
```

### 2. 构建应用

用 Android Studio 打开项目，点击 "Run" 按钮。

### 3. 使用应用

1. **权限授予**: 首次启动授予传感器和存储权限
2. **点击播放**: 点击右下角播放按钮开始采集和推理
3. **查看轨迹**: 上半部分显示实时运动轨迹
4. **查看数据**: 下半部分显示速度和传感器曲线
5. **导出数据**: 点击暂停自动保存 CSV 到 `/sdcard/RoNIN_Mobile/`

## 模型输入输出

**输入**: `(1, 6, 200)` - 1秒窗口 @ 200Hz
- 通道 0-2: 全局陀螺仪 (rad/s)
- 通道 3-5: 全局加速度 (m/s²)

**输出**: `(1, 2)` - 全局速度
- 维度 0: X 方向速度 (m/s)
- 维度 1: Y 方向速度 (m/s)

## 自定义修改

### 更换模型

在 `MainActivity.java` 中修改模型文件名：

```java
roninModel = new RoNINModelONNX(this, "your_model.onnx");
```

### 调整采样率

在 `SensorInputManager.java` 中修改：

```java
// 默认 200Hz
private static final int SAMPLE_RATE_US = 5000; // 5000us = 200Hz
```

## 性能优化

- 使用 `WakeLock` 保持 CPU 运行
- 后台线程处理传感器数据
- 0.5秒间隔 UI 刷新减少功耗
- ONNX Runtime 提供硬件加速支持

## 调试

应用包含调试信息栏，显示：
- 传感器采样率
- 模型加载状态
- 推理延迟

## 许可证

与主项目一致。
