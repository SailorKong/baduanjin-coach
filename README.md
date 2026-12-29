# 八段锦 · 跟练与动作测评

一款面向横屏 Android 平板的离线跟练应用。摄像头采集练习者的动作，左上角播放示范，右上角同步显示关键关节的实测值、示范值和差值。练习结束后可以查看八式得分、主要偏差和有效识别比例。

![八段锦首页](docs/home.png)

## 跟练体验

- **17 个入口**。整套约 12 分钟，八个单式各可选单遍或重复。所有课程共享一份原片，单式进度从 00:00 开始。
- **站位筛选**。在设置中拖动地面四角或整体移动梯形。用双脚中心判断入区，动作伸出梯形仍可正常跟踪。前后镜头分别保存区域。
- **方向独立设置**。默认后置、非镜像预览、同侧跟练。前置镜像预览与左右手的评分规则分开配置。
- **练习不中断**。手动开始后倒计时 3 秒。离开画面时进度照常走，重新入镜可以继续识别。支持暂停、继续和提前结算。
- **定式 70% + 节奏 30%**。只在 62 个标注定式附近计分。实时面板还会显示过渡动作。转头、攀足、提踵使用相对位置补充角度。
- **本地记录**。只保存最近十次的结算摘要与模式。无需账号，不录制摄像头视频，应用不申请联网、相册或麦克风权限。

适用于个人练习演示。分数描述单摄像头画面中的动作与示范的相似程度，无法评估发力、呼吸、精确转头角度或关节的真实三维活动范围。

## 开发与构建

使用 Kotlin、Jetpack Compose、CameraX、MediaPipe Pose Landmarker、Media3 ExoPlayer 和 Room。目标为 ARM64 平板，最低 API 28，目标 API 35，编译 SDK 36。建议使用 JDK 21，仓库包含 Gradle Wrapper。

**公开仓库不含教学视频、课程缩略图、从视频提取的姿态数据、模型文件、签名密钥和安装包。** 应用运行所需的私有资产在构建时本地生成。拥有已打包测试版的使用者可以直接安装 APK，无需执行下面的步骤。

### 只运行源码测试

设置 `ANDROID_HOME` 或 Android Studio 的 `local.properties`。首次运行需要获取 Gradle 依赖。

```sh
./gradlew :app:testDebugUnitTest
```

没有本地素材时，依赖真实示范数据的回放测试将标为跳过。几何、时间轴、评分、跟踪与记录结构测试可以独立运行。

若工作区的文件同步服务产生重复的中间文件，可在本机 `local.properties` 新增 `baduanjin.isolateBuild=true`，将 Android 模块构建目录改为 `.work/android-build.nosync/`。以下输出路径仍以默认的 `app/build/` 为例。

### 准备本地课程

将有使用权且与当前时间轴对应的完整版放到 `martial/baduanjin_standard.mp4`。参考构建使用 Python 3.12、16:9、25 fps、约 728 秒的原片。

```sh
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install -r tools/requirements.txt
python tools/prepare.py
./gradlew :app:testDebugUnitTest :app:lintPilot :app:assemblePilot
```

脚本在本机提取关键点、复查易错帧、计算角度与相对位置、生成八张封面。首次会从 Google 模型存储获取 Full 和 Lite，并校验文件摘要。也可以用 `--models 本地目录` 指定已准备好的 `full.task` 和 `lite.task`，用 `--source 本地视频路径` 指定原片。

更换不同拍法或时长的课程时，要重新核对 [区间和定式时间](docs/scoring.md)、直立标定段、缩略图时间和第六式的复检规则。相同时长不代表相同动作顺序。

测试版输出到 `app/build/outputs/apk/pilot/app-pilot.apk`。`pilot` 采用非调试运行配置，使用构建机的 Android 调试密钥签名，供本地侧载验证。更换签名后不能直接覆盖安装。

### 模拟器连续练习检查

在可丢弃的 Android ARM64 模拟器中安装带素材的 APK，首次授权摄像头，回到应用首页。使用装有 adb 的主机运行如下命令，将序列号替换为对应模拟器。

```sh
python tools/soak.py --serial emulator-5554 --opens 20 --rounds 11
```

[测试脚本](tools/soak.py) 通过实际 UI 反复进入和退出准备页，然后完成第八式单遍、再练和历史检查。脚本会写入真实的练习记录并触发最近十条淘汰规则，仅支持测试用模拟器。它会检查进程是否重启、镜头是否释放，并打印内存采样。需要系统镜像能够提供 `dumpsys media.camera` 的活动客户端列表。

## 代码导航

| 目录或文件 | 用途 |
| --- | --- |
| [课程表](app/src/main/java/com/sailorkong/baduanjin/Courses.kt) · [定式标注](app/src/main/assets/holds.csv) | 17 段本地时间轴、62 个定式中心 |
| [素材处理](tools/prepare.py) · [特征计算](tools/features.py) | 离线提取和模板生成 |
| [相机](app/src/main/java/com/sailorkong/baduanjin/Camera.kt) · [跟踪](app/src/main/java/com/sailorkong/baduanjin/Tracking.kt) | 预览、区域、选人、平滑、标定 |
| [动作特征](app/src/main/java/com/sailorkong/baduanjin/Pose.kt) · [匹配](app/src/main/java/com/sailorkong/baduanjin/Session.kt) · [评分](app/src/main/java/com/sailorkong/baduanjin/Score.kt) | 二维关节角、定式窗口、局部 DTW、汇总 |
| [练习页](app/src/main/java/com/sailorkong/baduanjin/Practice.kt) · [存储](app/src/main/java/com/sailorkong/baduanjin/Storage.kt) | 播放时钟、资源释放、结算与历史 |
| [自动化测试](app/src/test/java/com/sailorkong/baduanjin) | 合成数据、真实模板回放、异常路径 |

## 设计参考与素材

[MotionCoach](https://github.com/BMProjects/MotionCoach) 的分段对齐和逐关节比较、[fitness-action-eval](https://github.com/rjt2004/fitness-action-eval) 的标准模板和局部误差分析提供了设计参考。本项目围绕固定播放时钟、单人实时跟练和离线运行独立实现。详细规则见[课程、对齐与评分说明](docs/scoring.md)。

首页使用[生成的水墨插画](docs/artwork.md)，标题字取自 [Ma Shan Zheng](https://github.com/googlefonts/mashanzheng)，随附 [SIL Open Font License](app/src/main/assets/OFL.txt)。教学原片和使用者数据不在公开源码中。
