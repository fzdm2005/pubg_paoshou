# PUBG 迫击炮测距

在 PUBG 游戏中，用手机摄像头拍摄地图画面，自动识别地图标点并计算「我」与「我的标记点」的距离（米），为迫击炮发射提供依据。

## 功能

- **拍照**：使用摄像头拍摄包含 PUBG 地图的画面。
- **策略 A - 选“我”**：程序检测 4 个队友标点，用户点击其中一个作为「我」。
- **我的标记点**：与「我」同颜色的标记点即为「我的标记点」；多个同色时取距离「我」最近的一个。
- **网格**：识别地图最小网格（一格 = 100m），用于换算距离。
- **输出**：仅显示距离（米），暂不做迫击炮角度修正。

## 环境与构建

- Android Studio 推荐（Arctic Fox 或更新）
- JDK 17
- minSdk 24，targetSdk 34

**构建与运行：**

1. 用 Android Studio 打开项目根目录 `pubg_paoshou`，等待 Gradle 同步。
2. 连接真机并开启 USB 调试，或使用模拟器（部分模拟器相机可能不可用）。
3. 点击 Run 运行到设备。

若使用命令行且已安装 Gradle，可在项目根目录执行：

```bash
# 生成 wrapper（若没有 gradle-wrapper.jar）
gradle wrapper

# 构建
./gradlew assembleDebug   # macOS/Linux
gradlew.bat assembleDebug  # Windows
```

安装生成的 APK：`app/build/outputs/apk/debug/app-debug.apk`。

## 使用步骤

1. 打开应用，授予相机权限。
2. 将手机对准显示 PUBG 地图的屏幕（或已打开地图的游戏画面），点击「拍照识别」。
3. 等待分析完成，地图上会标出检测到的队友标点（彩色圆圈）。
4. **点击代表「我」的那个标点**。
5. 若检测到与「我」同色的标记点，会显示「距离：XXX 米」；若无则提示「未检测到您的标记点」。
6. 再次点击「拍照识别」可重新拍照。

## 识别说明

- **颜色**：当前按黄、绿、蓝、橙四种典型 PUBG 队友色做阈值检测，若游戏内配色不同，需在 `MapAnalyzer.kt` 中调整 `colorRanges` 的 HSV 范围。
- **网格**：通过灰度投影估计等间距线得到最小格边长；若识别不到则使用默认估算值，距离仅供参考。
- 建议在光线稳定、地图区域完整、标点清晰的情况下拍照，以提高识别率。

## 项目结构

- `app/src/main/java/com/pubg/paoshou/`
  - `MainActivity.kt`：拍照、分析流程与 UI。
  - `image/MapAnalyzer.kt`：网格识别、标点/标记点检测、距离计算。
  - `model/MapAnalysisResult.kt`：分析结果数据类。
  - `view/MapOverlayView.kt`：在地图上绘制检测点并处理「选我」点击。

## 许可与合规

仅供学习与个人娱乐使用。请遵守游戏厂商条款，勿在正式竞技或违规场景下使用。
