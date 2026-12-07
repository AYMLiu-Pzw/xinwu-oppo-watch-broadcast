# 心坞 · 手表心率广播

<img src="docs/icon.png" alt="心坞图标" width="104" />

[![Latest release](https://img.shields.io/github/v/release/AYMLiu-Pzw/xinwu-oppo-watch-broadcast)](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](https://www.android.com/)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

心坞（Xinwu Pulse）的 Android / Wear OS 手表端心率广播工具。它把手表实时心率和电量转换为标准 BLE 服务，供心坞、运动设备或其他支持标准心率服务的接收端使用。

本项目优先针对 OPPO Watch 做了兼容优化，但核心协议不依赖设备序列号、账户或本机配置。

<p align="left">
  <img src="docs/screenshot.png" width="260" alt="心坞手表端显示 69 BPM">
</p>

<p align="left"><sub>实时 BPM、电量、广播状态与手动连接状态</sub></p>

<details>
<summary><strong>查看兼容性自检完整长截图</strong></summary>

<p align="left">
  <img src="docs/compatibility.png" width="320" alt="兼容性自检长截图">
</p>

<p align="left"><sub>从系统版本到后台保护，逐项检查手表端能否进行标准心率广播</sub></p>

</details>

## 功能

- 广播标准心率服务 `0x180D`
- 心率测量特征 `0x2A37`
- 手腕位置特征 `0x2A38`
- 广播标准电池服务 `0x180F`
- 电量特征 `0x2A19`，支持读取和通知
- 手表端实时显示 BPM、电量与连接状态
- 左右横滑或点击提示，在主界面与兼容性自检页之间切换
- 连接期间维持当前广播，避免 OPPO 因反复重启广播而更换随机地址
- 设备名与标准心率服务放在同一条可连接广播中，Windows 无需依赖扫描响应判断设备
- 最后一个电脑连接断开后延迟重建可连接广播，并重新开启低延迟窗口
- 检查心率传感器、权限、GATT 服务、BLE 广播和后台保护状态
- 前台服务持续运行，支持息屏广播
- 蓝牙关闭后保留运行状态，重新开启后恢复
- 检测到心率长时间没有数据时，自动尝试唤起 OPPO 系统心率测量
- 应用本身不申请网络权限，不上传心率或设备信息

## 兼容性自检

主界面和自检页支持双向横滑切换，也可以点击“点击查看兼容性”进入。

自检页会读取应用的真实运行状态，而不是只展示静态说明：

| 检查项 | 含义 |
| --- | --- |
| 系统版本 | 手表是否达到 Android 8.0 及以上 |
| 心率传感器 | 系统是否向应用开放 `TYPE_HEART_RATE` 标准心率传感器 |
| 心率权限 | 应用是否获得身体传感器权限 |
| 心率数据服务 | GATT 服务是否成功建立，供电脑读取和接收心率 |
| 蓝牙广播 | 手表是否能作为 BLE 外设被电脑搜索并连接 |
| 后台运行 | 是否已设置电池保护，用于帮助息屏后持续广播 |

`TYPE_HEART_RATE` 是 Android 对标准心率传感器的系统名称。GATT 是电脑连接手表后读取、通知心率的蓝牙数据服务结构，不是单独硬件。

当页面显示“当前条件满足”时，说明应用已经成功建立心率数据服务并开启标准 BLE 广播。息屏持续能力仍建议在实际设备上锁屏 30 秒后复查。

## 兼容性

核心协议和广播逻辑适用于能够侧载本 APK 的 Android / Wear OS 设备，并优先适配 **OPPO Watch 系列**。不同型号和固件对身体传感器、BLE 外设广播及后台运行的开放程度不同，因此不能把任意型号视为已经逐台验证。

| 设备类型 | 当前结论 |
| --- | --- |
| OPPO Watch 3 `OWW212` | 已实测心率、电量、息屏广播与兼容性自检 |
| 其他 OPPO Watch | 部分型号可按 Android 能力尝试，需实机验证 |
| 三星 Galaxy Watch 4 及以后、小米 Watch 2 等 Wear OS 手表 | 可尝试，取决于系统权限和后台策略 |
| 其他 Android 手表 | 可安装不代表可广播，需通过自检确认 |
| 华为 HarmonyOS、Amazfit Zepp OS、vivo BlueOS | 通常不能直接安装 APK，需要平台原生实现 |
| 小米手环及其他封闭 RTOS 手环 | 通常没有 APK 入口；优先检查官方心率广播 |
| Apple Watch | 不能安装 APK，需要使用 watchOS 原生方案 |

### 最低条件

1. 允许安装 Android APK 或进行 ADB 侧载。
2. 系统向第三方应用开放 `TYPE_HEART_RATE` 传感器。
3. 蓝牙和系统允许应用建立可连接的 BLE GATT Server。
4. 系统允许应用进行可连接 BLE 外设广播。
5. 厂商系统允许前台服务在息屏后持续运行。

“APK 安装成功”只代表第一项通过。实际使用前应以兼容性自检结果为准。

### 通用部分

- 使用 Android 标准 `Sensor.TYPE_HEART_RATE`
- 建立标准 BLE GATT Server
- 广播 `0x180D / 0x2A37 / 0x2A38`
- 读取并通知 `0x180F / 0x2A19`
- 使用通用前台服务、权限检查和本地状态保存

### OPPO 专属优化

检测到心率长时间没有数据时，应用会尝试打开 OPPO 系统心率测量页来唤醒传感器。该操作在其他品牌设备上会失败并被安全忽略，不会阻止应用启动或 BLE 广播。

已实测：

- OPPO Watch 3（`OWW212`，Android 11 / API 30）
- 标准心率与电量服务广播成功
- 心坞可连接并接收实时心率
- 息屏及拔掉 USB 调试线后仍可继续广播

## 安装

从 [Releases](https://github.com/AYMLiu-Pzw/xinwu-oppo-watch-broadcast/releases/latest) 下载 APK，或在开启 USB 调试后执行：

```powershell
adb install -r HeartBroadcast-0.4.25.apk
```

首次打开时需要授予：

- 身体传感器权限
- 蓝牙连接和广播权限
- 通知权限（建议开启，但拒绝后广播仍可运行）

建议同时允许后台运行或关闭该应用的电池优化。

## 使用

1. 在手表的应用列表中找到并打开“心率广播”。
2. 点击顶部“开始广播”。
3. 戴紧手表，等待界面显示 BPM。
4. 在心坞或其他接收端中扫描标准 BLE 心率设备并连接。
5. 向左或向右横滑，进入兼容性自检并确认各项状态。
6. 不再使用时点击“停止广播”。

部分 OPPO 固件会在传感器未出数时自动打开系统心率测量界面。这是为了主动启动心率测量，不代表应用跳出了广播状态。其他品牌如果没有对应系统页面，需要先手动开启厂商的心率测量或运动模式。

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

- 当前 APK 使用开发环境签名，适合侧载试用。
- 不同 Android / Wear OS 型号的系统权限、后台策略和传感器实现可能不同。
- 标准 BLE 服务保持一致，但不保证所有设备出数速度、息屏稳定性和自动唤醒效果完全相同。
- 应用无法绕过系统的“强行停止”、权限撤销或厂商级后台清理。
- 对于不支持 Android APK 的手表或手环，本项目不能通过普通刷入 APK 解决。

## 隐私

应用只在本机通过 BLE 传输心率和电量，不申请 `INTERNET` 权限，不保存、上传或分析健康数据。

## 声明

本项目是心坞的配套工具，与 OPPO 无隶属或官方合作关系。OPPO Watch 等名称仅用于说明兼容设备。

## 许可证

[Apache License 2.0](LICENSE)
