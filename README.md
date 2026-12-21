# PixSplice

> **English** | [简体中文](#简体中文)

PixSplice is an Android image utility for pixel-precise cropping, batch cropping, long-image stitching, and image upscaling. It brings four focused image workflows together in one lightweight app.

## Features

### Single-image cropping

- Choose an image and enter the exact output width and height in pixels.
- Position the crop area with a nine-point anchor selector.
- Choose whether the crop should favor sharp pixels or smooth resampling.
- Switch the editor canvas between black, white, gray, and transparent backgrounds to inspect image edges.
- Save and reuse crop templates, with separate default templates for single and batch workflows.

### Batch cropping

- Select multiple images and apply one target width and height to the whole batch.
- Set a shared crop anchor, or adjust the crop position of individual images.
- Review which images have individual adjustments before exporting.
- See batch progress and a summary of successful and failed items.

### Long-image stitching

- Combine multiple images into a vertical or horizontal strip.
- Reorder or remove images before saving.
- Adjust crop boundaries per image or apply a consistent crop across the strip.
- Preview the assembled result and save it to the device gallery.

### Image upscaling

- Enlarge an image using 2×, 3×, or 4× presets, or enter custom output dimensions.
- Choose between Lanczos resampling and an FSR-based upscaling path.
- Set sharpening strength from off to high.
- Compare the original and upscaled preview with a draggable divider.
- The app checks the output pixel limit and reports when an image is too large to process.

### General

- Chinese and English interface resources; the app follows the device language.
- Light and dark themes.
- Image output supports JPEG, PNG, and WebP where supported by the Android version.

## Requirements

- Android 5.0 (API 21) or later.
- Android Studio with a compatible Android Gradle Plugin 9.1.1 setup, or a compatible Gradle installation.
- JDK 17 for building the project.

The project currently targets Android API 37. Actual availability of newer platform behavior depends on the device's Android version.

## Build

Clone the repository and open the project directory in Android Studio, then sync and build the `app` module.

There is currently no Gradle Wrapper checked into this repository. If Gradle is installed and configured locally, build a debug APK from the project root with:

```bash
gradle :app:assembleDebug
```

The APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To create a release build, configure your own signing key using the properties expected by `app/build.gradle`. Do not commit private signing keys or `keystore.properties` to a public repository.

## Project structure

```text
.
├── app/
│   └── src/main/
│       ├── java/Pix/Splice/     # Activities, image processing, and UI components
│       └── res/                 # Layouts, drawables, and localized strings
├── build.gradle
├── settings.gradle
└── README.md
```

## License

This project is distributed under the terms in [`LICENSE`](LICENSE). Review that file before using, modifying, or redistributing the project; it contains additional conditions beyond a standard MIT license.

---

## 简体中文

PixSplice 是一款 Android 图片处理工具，提供像素级裁剪、批量裁剪、长图拼接和图片放大功能。四种常用图片处理流程集中在一个轻量应用中。

## 功能

### 单张裁剪

- 选择图片，并输入精确的输出宽高（像素）。
- 使用九宫格方位选择裁剪区域的位置。
- 选择偏向锐利像素或平滑重采样的处理方式。
- 将编辑画布切换为黑色、白色、灰色或透明背景，方便检查图片边缘。
- 保存并复用裁剪模板；单张与批量模式可分别设置默认模板。

### 批量裁剪

- 一次选择多张图片，为整批图片设置统一的目标宽高。
- 设置所有图片共用的裁剪方位，也可以单独调整每张图片。
- 导出前查看哪些图片经过了单独调整。
- 查看处理进度，以及成功和失败数量汇总。

### 长图拼接

- 将多张图片拼接为纵向或横向长图。
- 保存前可调整图片顺序或移除图片。
- 可逐张调整裁剪边界，也可对整条拼接图应用统一裁剪。
- 预览拼接结果并保存到设备相册。

### 图片放大

- 使用 2×、3×、4×预设放大图片，也可以输入自定义输出尺寸。
- 可选择 Lanczos 重采样或基于 FSR 的放大处理路径。
- 锐化强度可从关闭调整到高。
- 使用可拖动分界线对比原图与放大预览。
- 应用会检查输出像素上限，并在图片过大而无法处理时提示用户。

### 通用功能

- 提供简体中文和英文界面，并跟随设备语言显示。
- 支持浅色和深色主题。
- 图片输出支持 JPEG、PNG；WebP 支持情况取决于 Android 版本。

## 环境要求

- Android 5.0（API 21）或更高版本。
- Android Studio（配置兼容 Android Gradle Plugin 9.1.1），或兼容的 Gradle 环境。
- 使用 JDK 17 构建。

项目当前的目标 Android API 为 37。较新平台功能能否使用，取决于设备运行的 Android 版本。

## 构建

克隆仓库后，在 Android Studio 中打开项目目录，同步项目并构建 `app` 模块。

当前仓库未包含 Gradle Wrapper。如果本机已安装并配置 Gradle，可在项目根目录运行以下命令构建 Debug APK：

```bash
gradle :app:assembleDebug
```

生成的 APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

如需构建 Release 版本，请使用自己的签名密钥，并按 `app/build.gradle` 中读取的属性配置签名。不要将私有签名密钥或 `keystore.properties` 提交到公开仓库。

## 项目结构

```text
.
├── app/
│   └── src/main/
│       ├── java/Pix/Splice/     # Activity、图片处理逻辑与界面组件
│       └── res/                 # 布局、图片资源与本地化字符串
├── build.gradle
├── settings.gradle
└── README.md
```

## 许可证

本项目遵循 [`LICENSE`](LICENSE) 中列出的条款。使用、修改或重新分发前请先阅读该文件；其中包含标准 MIT 许可证以外的附加条件。
