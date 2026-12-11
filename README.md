# 黑屏计时器 / BlackTimer

[简体中文](#简体中文) · [English](#english)

---

## 简体中文

一款极简的 Android 黑屏计时器：全屏纯黑、无按钮干扰、大字计时，练时间感神器。

![截图 Screenshot](docs/screenshot.png)

### 功能
- **轻触屏幕**：开始 / 停止
- **长按屏幕**：重置归零
- **盲猜模式**（左下角）：开始后隐藏数字，凭感觉按停，停下即退出盲猜并显示本次实际用时
- **挑战模式**（底部中间）：设定目标时长，按停后显示 实际用时 + 偏差
- **横屏 / 竖屏切换**（右下角），横竖屏自动适配字号

### 构建
- minSdk 24 / targetSdk 37
- 使用 Android SDK build-tools + JDK，通过 build.ps1 手动构建（aapt2 / d8 / zipalign / apksigner）

### 下载
见 [Releases](../../releases)。

---

## English

A minimal black-screen stopwatch for Android: full-black screen, no clutter, big digits — great for training your sense of time.

### Features
- **Tap**: start / stop
- **Long-press**: reset to zero
- **Blind mode** (bottom-left): hide the digits, stop by feel, then it shows the actual elapsed time
- **Challenge mode** (bottom-center): set a target time; after stopping it shows actual time + deviation
- **Rotate button** (bottom-right): landscape / portrait, auto-fit font size

### Build
minSdk 24 / targetSdk 37. Built manually with Android SDK build-tools + JDK via build.ps1.

### Download
See [Releases](../../releases).

## License
[MIT](LICENSE)
