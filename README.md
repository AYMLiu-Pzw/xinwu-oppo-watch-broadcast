# 心坞 · 手表心率广播

<img src="docs/icon.png" alt="心坞图标" width="104" />

[![Latest release](https://img.shields.io/github/v/release/AYMLiu-Pzw/xinwu-oppo-watch-broadcast)](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](https://www.android.com/)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

心坞（Xinwu Pulse）的 Android / Wear OS 手表端心率广播工具。  
它将手表心率和电量转换为标准 BLE 服务，供心坞、运动设备或其他支持标准心率服务的接收端使用。

<p align="left">
  <img src="docs/screenshot.png" width="260" alt="心坞手表端显示实时 BPM">
</p>

<p align="left"><sub>实时心率、电量、连接状态与广播控制</sub></p>

<details>
<summary><strong>兼容性自检长截图</strong></summary>

<p align="left">
  <img src="docs/compatibility.png" width="320" alt="兼容性自检长截图">
</p>

</details>

## 主要功能

- 广播标准心率服务 `0x180D / 0x2A37 / 0x2A38`
- 广播标准电池服务 `0x180F / 0x2A19`
- 实时显示心率、电量和连接状态
- 左右横滑进入兼容性自检，也可点击底部提示进入
- 检查系统、传感器、权限、GATT、BLE 广播和后台保护
- 支持息屏运行、蓝牙恢复和自动重连
- OPPO 设备无心率数据时，自动尝试打开系统测量页
- 不申请网络权限，不上传健康数据

## 使用

1. 打开“心率广播”并授予身体传感器、蓝牙和通知权限。
2. 点击顶部“开始广播”，戴紧手表并等待 BPM 出现。
3. 在电脑端或其他接收设备中连接标准 BLE 心率设备。
4. 向左或向右横滑，检查兼容性状态。
5. 不使用时点击“停止广播”。

首次使用建议允许后台运行或关闭电池优化。部分 OPPO 固件会自动打开系统心率测量页，这是正常现象。

## 兼容性

本应用适用于能够侧载 Android APK 的 Android 8.0+ / Wear OS 设备。

| 设备平台 | 当前情况 |
| --- | --- |
| OPPO Watch 3 `OWW212` | 已实测心率、电量、息屏广播和重连 |
| 其他 OPPO Watch、三星 Wear OS、小米 Wear OS 等 | 可按 Android 能力尝试，以实机自检为准 |
| 华为 HarmonyOS、Amazfit Zepp OS、vivo BlueOS | 通常不能安装 Android APK，需要平台原生应用 |
| Apple Watch | 仅支持 watchOS 原生方案 |
| 小米手环及封闭 RTOS 手环 | 通常没有 APK 入口，优先检查官方心率广播 |

设备需要同时满足：

- 允许安装 APK 或进行 ADB 侧载
- 向第三方应用开放 `TYPE_HEART_RATE`
- 支持可连接的 BLE GATT Server 和外设广播
- 允许前台服务在息屏后继续运行

能安装 APK 不等于一定能广播，最终以手表内的兼容性自检为准。

## 兼容性自检

| 检查项 | 说明 |
| --- | --- |
| 系统版本 | 是否达到 Android 8.0 及以上 |
| 心率传感器 | 是否发现 `TYPE_HEART_RATE` |
| 心率权限 | 是否允许读取身体传感器 |
| 心率数据服务 | GATT 是否创建成功 |
| 蓝牙广播 | 是否能被电脑搜索并连接 |
| 后台运行 | 是否已设置电池保护 |

`TYPE_HEART_RATE` 是 Android 的标准心率传感器名称。GATT 是电脑连接手表后读取和接收心率的数据服务结构。  
显示“当前条件满足”时，心率服务与 BLE 广播均已成功启动；息屏稳定性仍建议实际锁屏 30 秒验证。

## 安装

从 [Releases](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest) 下载 APK，或执行：

```powershell
adb install -r HeartBroadcast-0.4.25.apk
```

## 技术协议

| Service | Characteristic | 用途 |
| --- | --- | --- |
| `0x180D` | `0x2A37` | 心率测量通知 |
| `0x180D` | `0x2A38` | 佩戴位置，固定为手腕 |
| `0x180F` | `0x2A19` | 设备电量，0–100% |

## 构建

需要 JDK 17、Android SDK 35 和 Gradle 8.10.2。

```powershell
./gradlew assembleDebug
```

输出：`app/build/outputs/apk/debug/app-debug.apk`

## 已知限制

- APK 使用开发签名，适合侧载使用。
- 不同厂商对传感器、BLE 外设广播和后台运行的限制不同。
- 无法绕过系统强制停止、权限撤销或厂商后台清理。
- 不支持 Android APK 的手表不能通过刷入本 APK 解决。

## 隐私与声明

应用仅通过本机 BLE 传输心率和电量，不保存或上传健康数据。

本项目是心坞的配套工具，与 OPPO 无隶属或官方合作关系。设备名称仅用于说明兼容范围。

[Apache License 2.0](LICENSE)
