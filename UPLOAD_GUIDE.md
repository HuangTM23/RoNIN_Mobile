# GitHub 上传指南

## 方法一：使用自动脚本 (推荐)

```bash
cd /home/dawn/codes/python/CB_Nav6
./github_upload.sh
```

按提示操作即可。

## 方法二：手动上传

### 1. 创建 GitHub 仓库

访问 https://github.com/new 创建新仓库：
- 仓库名: `RoNIN-Mobile` (建议)
- 描述: "基于深度学习的智能手机惯性导航系统"
- **不要** 勾选 "Initialize this repository with a README"
- 选择 Public 或 Private

### 2. 本地准备

```bash
cd /home/dawn/codes/python/CB_Nav6

# 初始化 Git
git init

# 配置用户信息 (如果未配置)
git config user.name "你的GitHub用户名"
git config user.email "你的邮箱"

# 添加文件
git add README.md .gitignore
git add ronin/source/ ronin/lists/ ronin/*.py ronin/*.txt ronin/*.md
git add android/app/src/ android/*.gradle android/gradlew android/*.properties android/*.md
[ -d android/gradle ] && git add android/gradle/

# 提交
git commit -m "Initial commit: RoNIN Mobile complete project"
```

### 3. 推送到 GitHub

```bash
# 添加远程仓库 (替换为你的用户名)
git remote add origin https://github.com/你的用户名/RoNIN-Mobile.git

# 推送
git branch -M main
git push -u origin main
```

## 上传内容清单

### ✅ 包含的文件

| 目录 | 内容 | 大小 |
|------|------|------|
| `ronin/source/` | Python 训练源代码 | ~50KB |
| `ronin/lists/` | 数据划分列表 | ~5KB |
| `ronin/*.py` | 导出脚本 | ~5KB |
| `ronin/*.md` | 文档 | ~10KB |
| `android/app/src/` | Android 应用源码 | ~100KB |
| `android/*.gradle` | Gradle 配置 | ~5KB |
| `android/gradle/` | Gradle Wrapper | ~70KB |

### ❌ 排除的文件 (通过 .gitignore)

- `data/` - 数据集 (~19GB)
- `output/` - 训练输出 (~1.4GB)
- `checkpoints/` - 模型检查点 (~50MB)
- `*.onnx` - 模型文件 (~6MB)
- `*.pt`, `*.pth` - PyTorch 模型
- `__pycache__/`, `.gradle/`, `build/` - 临时文件

## 上传后用户如何使用

### 训练模型

```bash
git clone https://github.com/你的用户名/RoNIN-Mobile.git
cd RoNIN-Mobile/ronin
pip install -r requirements.txt
# 下载数据集到 data/ 目录
python source/ronin_mobilenet.py --mode train ...
```

### 运行 Android 应用

1. 用 Android Studio 打开 `android/` 文件夹
2. 将训练好的 `ronin_mobilenet.onnx` 放入 `app/src/main/assets/`
3. 点击 Run 运行

## 注意事项

1. **模型文件**: ONNX 模型 (~6MB) 被排除在版本控制外，需要单独提供下载链接
2. **数据集**: 数据集 (~19GB) 需要用户自行下载
3. **预训练模型**: 建议在 GitHub Releases 中提供预训练模型下载

## 添加预训练模型到 Releases

1. 在 GitHub 仓库页面点击 "Releases"
2. 点击 "Create a new release"
3. 上传 `ronin_mobilenet.onnx` 作为附件
4. 用户可以直接下载使用
