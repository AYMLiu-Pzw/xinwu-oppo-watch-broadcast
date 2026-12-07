# Xinwu OPPO Watch Broadcast

<img src="docs/icon.png" alt="Xinwu icon" width="96" />

[![Latest release](https://img.shields.io/github/v/release/AYMLiu-Pzw/xinwu-oppo-watch-broadcast)](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

心坞（Xinwu Pulse）的 OPPO Watch 端附属应用。它将手表读取到的实时心率和电量转换为标准 BLE 服务，供心坞、运动设备或其他支持标准心率服务的接收端使用。

![Xinwu OPPO Watch Broadcast](docs/screenshot.png)

## 功能

- 广播标准心率服务 `0x180D`
- 心率测量特征 `0x2A37`
- 手腕位置特征 `0x2A38`
- 广播标准电池服务 `0x180F`
- 电量特征 `0x2A19`，支持读取和通知
- 前台服务持续运行，支持息屏广播
- 蓝牙关闭后保留运行状态，重新开启后恢复
- 检测到心率迟迟没有数据时，自动唤起 OPPO 系统心率测量
- 简洁手表界面：开始/停止广播、实时 BPM、连接状态
- 应用本身不申请网络权限，不上传心率或设备信息

## 兼容性

本项目面向 **OPPO Watch 系列**，但不同型号和固件对 APK、身体传感器及 BLE 外设广播的开放程度不同，因此不能把“OPPO Watch 全系”视为已经逐台验证。

已实测：

- OPPO Watch 3（`OWW212`，Android 11 / API 30）
- 标准心率和电量服务广播成功
- 心坞可连接并接收实时心率
- 息屏及拔掉 USB 调试线后仍可继续广播

其他 OPPO Watch 型号可以按以下条件判断是否可尝试：

1. 允许安装 Android APK 或进行 ADB 侧载。
2. 系统向第三方应用开放 `TYPE_HEART_RATE` 传感器。
3. 蓝牙和系统允许应用建立可连接的 BLE GATT Server。
4. 厂商系统允许前台服务在息屏后持续运行。

满足以上条件也不代表所有固件都一定成功，实际结果以设备测试为准。

## 安装

从 [Releases](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest) 下载 APK，或在开启 USB 调试后执行：

```powershell
adb install -r HeartBroadcast-0.4.8.apk
```

首次打开时需要授予：

- 身体传感器权限
- 蓝牙连接和广播权限
- 通知权限（建议开启，但拒绝后广播仍可运行）

建议同时允许后台运行或关闭该应用的电池优化。

## 使用

1. 在 OPPO Watch 上打开“心率广播”。
2. 点击顶部“开始广播”。
3. 戴紧手表，等待界面显示 BPM。
4. 在心坞或其他接收端中扫描标准 BLE 心率设备并连接。
5. 不再使用时点击“停止广播”。

部分 OPPO 固件会在传感器未出数时自动打开系统心率测量界面。这是为了主动启动心率测量，不代表应用跳出了广播状态。

## 协议

| Service | Characteristic | 用途 |
| --- | --- | --- |
| `0x180D` | `0x2A37` | 心率测量通知 |
| `0x180D` | `0x2A38` | 传感器佩戴位置，固定为手腕 |
| `0x180F` | `0x2A19` | 设备电量，0–100% |

## 构建

环境要求：

- JDK 17
- Android SDK 35
- Gradle 8.10.2

```powershell
./gradlew assembleDebug
```

构建结果：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 已知限制

- 当前 Release APK 使用开发环境签名，适合侧载试用。
- 不同 OPPO 型号的系统权限、后台策略和传感器实现可能不同。
- 应用无法绕过系统的“强行停止”、权限撤销或厂商级后台清理。
- 对于不支持 Android APK 的手表或手环，本项目不能通过普通刷入 APK 解决。

## 隐私

应用只在本机通过 BLE 传输心率和电量，不申请 `INTERNET` 权限，不保存、上传或分析健康数据。

## 声明

本项目是心坞的配套工具，与 OPPO 无隶属或官方合作关系。OPPO Watch 等名称仅用于说明兼容设备。

## 许可证

[Apache License 2.0](LICENSE)
