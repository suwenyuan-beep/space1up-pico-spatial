# Space 1UP · 复古游戏宇宙

**PICO OS 6 原生空间复古游戏博物馆与多核心模拟器（PICO Space Program 2026）**  
**Spatial 3D Retro Game Museum & Multi-Core Libretro Emulator for PICO OS 6**

[![PICO Spatial SDK](https://img.shields.io/badge/PICO%20Spatial%20SDK-6.2.8-00A8E8?style=flat-square)](#)
[![Target OS](https://img.shields.io/badge/Target-PICO%20OS%206-38BDF8?style=flat-square)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.20-7F52FF?style=flat-square)](#)
[![License](https://img.shields.io/badge/License-Apache%202.0-22C55E?style=flat-square)](LICENSE)

---

## 项目简介 / Overview

**《Space 1UP 复古游戏宇宙》** 是面向 **PICO Space Program 2026（Android Spatial 赛道）** 打造的原生空间应用，使用 **PICO Spatial SDK 6.2.8 + Kotlin / Jetpack Compose + C++ JNI Libretro Bridge** 构建。

应用将复古游戏收藏馆与实时可玩的模拟器深度结合：
- **空间展馆与 3D 藏品**：内置 178 个 3D 主机、卡带、光盘、厂商微缩场景与展示架模型，支持多窗口协同（主浏览窗 `Form.Planar` + 独立 3D 电视/掌机 `Form.Volumetric` 窗口 + 全沉浸 MR 展厅 `FullStage`）。
- **零重力互动实验室**：支持在混合现实空间中释放无重力漂浮的 3D 卡带/游戏盒池，结合房间边界碰撞物理自由抓取与投掷。
- **多核心 Libretro 原生模拟**：集成 C++17 JNI 桥接（`retro_bridge`）与多平台 ARM64 Libretro 核心（FC / SFC / GBA / MD / PS1 / 街机 FBNeo），内置免费开源试玩 ROM，开箱即可真机游玩。
- **本地数据扩展**：支持在应用设置中配置与扫描本地 ROM 目录、媒体封面/视频包及自定义背景音乐。

---

## 工程结构 / Project Structure

```text
.
├── app/
│   ├── build.gradle.kts              # Android Spatial 模块（AGP 8.13.2 / SDK 35 / CMake 3.22.1）
│   └── src/main/
│       ├── AndroidManifest.xml       # Planar 主窗 + Volumetric 3D 电视副窗声明
│       ├── cpp/                      # C++17 JNI Libretro 桥接源码（CMakeLists.txt + libretro_bridge.cpp）
│       ├── java/com/yuha/picoretromuseum/
│       │   ├── emulator/             # Libretro 引擎、ROM 解析、音频与手柄映射
│       │   ├── spatial3d/            # 3D 主机展台、微缩场景、无重力物理、Volumetric 电视窗
│       │   ├── ui/                   # Planar 浏览界面、游戏内快捷控制面板
│       │   ├── repository/           # SQLite 游戏目录仓库
│       │   └── state/                # 全局状态管理与本地目录扫描
│       ├── jniLibs/arm64-v8a/        # 预编译 ARM64 Libretro 模拟器核心
│       └── assets/                   # 3D .glb 模型、SQLite 目录库、封面/预览图、试玩 ROM 与 BGM
├── gradle/                           # Gradle 8.13 Wrapper + Version Catalog
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 本地构建 / Build

环境要求：JDK 17、Android SDK 35、CMake 3.22.1、AGP 默认 NDK。

```bash
# 构建 Release APK（PICO Vibe Lab 云端打包同款命令）
./gradlew assembleRelease
```

构建产物位于 `app/build/outputs/apk/release/app-release-unsigned.apk`（Vibe Lab 平台提交后由云端统一签名）。

---

## 开源协议 / License

本项目采用 **Apache License 2.0** 协议开源，详见 [LICENSE](LICENSE)。
