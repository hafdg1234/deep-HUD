# HudDiag —— 哈弗大狗 HUD 侦察/试验 App（V0）

目标：在不改任何车载文件的前提下，用 **adb 装一个普通 APK** 就把下面这些事做完：

1. 确认 QNX `hud_overlay` 是否在听 9508（`HUDH` 心跳）
2. 往 HUD 推测试图（标定网格 / 彩条 / 定位块）——**验证 HUDI 通道 + 量原厂元素坐标**
3. 发 `HUD1` 灯探针，肉眼确定“颜色字节 / 方向字节”到底用哪套编码
4. 抓高德车机版全部动态广播（`AUTONAVI_STANDARD_BROADCAST_SEND` 等），把 `KEY_TYPE` 和所有 extras 落盘
5. 反射枚举本车 `CarProperty`（车速 / 油耗 / 续航 / 挡位…），解决“油耗数据从哪来”
6. `root 诊断`：一次打印 `id` / `ip addr` / `conntrack 9508` / `iptables -t nat OUTPUT` / `/persistence/hud_overlay`

日志落在：
`/sdcard/Android/data/com.hudlab.diag/files/logs/hud_YYYYMMDD_HHmmss.log`

---

## 用 GitHub Actions 构建（不需要本地 Android SDK）

1. 在 GitHub 新建一个 **空仓库**（Public / Private 都行）。
2. 把本目录（`HudDiag/`）里的**全部内容**上传到仓库根目录，注意 `.github/workflows/build.yml` 要一起传（含 `.github` 隐藏目录）。
3. 推上去后进 **Actions → build-apk**，等 3~5 分钟。
4. 在运行详情页底部 **Artifacts** 下载 `HudDiag-debug`，解压得到 `app-debug.apk`。
5. 装到车机：

```powershell
adb install -r app-debug.apk
adb shell am start -n com.hudlab.diag/.MainActivity
```

也可以在自己的仓库 `Actions` 页面点 **Run workflow** 手动触发。

> 构建参数：AGP 8.5.2 / Gradle 8.7 / JDK 17 / compileSdk 34 / minSdk 28 / targetSdk 28。
> targetSdk 特意压到 28，避免 Android 12+ 的前台服务类型限制；车机是 Android 9。

---

## 上车前的两步准备

1. **停掉会抢通道的 App**：`西瓜投屏` / `投屏助手` 若开着 HUD 推送，会和本 App 抢同一张 overlay 贴图，现象是画面来回跳。测试前先退出它们。
2. **检查有没有 iptables 劫持**（西瓜 App 会把发往 `192.168.10.1:9508` 的 HUDI 包 REDIRECT 到本机 19508）：

```powershell
adb shell su -c "iptables -t nat -S OUTPUT | grep 19508"
```

有输出就先把它删掉（把 `-I` 换成 `-D` 重放那条规则），否则本 App 推的图会被截走。

---

## App 里每个按钮怎么用

| 按钮 | 作用 | 期望结果 |
|---|---|---|
| **探活** | 发 `HUDH` 12B | 日志出现 `PONG xx ms 屏=480x240` → 通道通 |
| **保活 开/关** | 每 1s 发一帧 `HUD1` 空帧 | 保持 overlay 不被判空闲（停 5s 会回原厂画面） |
| **推网格** | 480×240 网格 PNG（其余全透明） | 风挡上出现网格 → HUDI 通；**同时能读出原厂元素坐标** |
| **推彩条** | 8 色竖条全屏 | 验证颜色通道没串（红绿蓝是否对） |
| **推定位块** | 只有四角/中心/边中点小块 | 拍照后能量出整块画布的边界和中心 |
| **灯探针 开/关** | 5s 一换相：相0 颜色 1/2/3/4，相1 方向 1/2/3/4 | 肉眼记录：哪些字节出红/黄/绿、哪些出左/直/掉头/右 |
| **清屏** | `HUD1 mode=0` + `HUDI clear` | HUD 立刻回原厂 |
| **广播录制 开/关** | 注册高德广播并全量 dump | 日志里出现 `KEY_TYPE=...` 和一堆 extras |
| **请求车道 / 请求地图态** | 向高德发 `KEY_TYPE=10062 / 10061` | 高德回推对应广播（配合录制看） |
| **车辆信号 开/关** | 反射枚举 + 1s 轮询 CarProperty | 首次会 dump 全车属性清单（id + 名称） |
| **root 诊断** | `su -c` 跑 6 条只读命令 | 一次拿到网段 / QNX IP / iptables / 二进制路径 |
| **重推上一张** | 重发缓存的 PNG | 用来确认“内容不变时重发”会不会被 overlay 丢掉 |
| **清空日志** | 只清屏幕 | 不动日志文件 |

---

## 关键协议（本 App 的实现，可直接对照文档）

```
HUDH  12B   48 55 44 48 | 01 00 | 01 00 | 01 00 00 00
HUD1  44B   'HUD1' u32 | 03 00 | seq | mode | nLights | nLanes=0 | 00
            4×4B 灯(color,dir,u16cd) | 10B 车道(255) | 00 00 | originX | originY
HUDI  30B+  'HUDI' | u16 1 | u16 session | x | y | w | h | flag=1 | clear
            | chunkIdx | chunkCount | payloadLen(≤1200) | 0 | totalLen | payload
```

- 一张图所有分片 **session 相同**（对应文档里的 `seq`），`totalLen` 相同
- 顺序：**先 `HUD1` 空帧，再 `HUDI` 分片**
- `HUD1 mode=0` 只清灯/车道，**不清贴图**；清贴图用 `HUDI clear=1`

---

## 已知限制（V0）

- 没有前台 Service：退到后台可能被冻结，测试时请保持 App 在前台、屏幕常亮（已设 `FLAG_KEEP_SCREEN_ON`）
- 没有做图片缓存/差分：每次推图都重新编码（480×240 纯色图约 2~6KB，网格图约 10~20KB）
- `CarProperty` 走反射，不同固件的 `getPropertyValue` 签名不一样，日志里会打印实际用了哪个签名
- 广播录制只 dump 值，不做业务解析（解析在下一版 UI 版里做）
