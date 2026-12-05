<div align="center">

# fcmfix · OxygenOS 16 增强版

**让 FCM 唤醒已停止的应用 · 穿透 oplus 启动闸门 · Material 3 全新界面**

[![Platform](https://img.shields.io/badge/platform-Android%2010%2B-3DDC84?logo=android&logoColor=white)](#兼容性)
[![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-4338CA?logo=x)](#构建)
[![UI](https://img.shields.io/badge/UI-Compose%20Material%203-7F52FF?logo=jetpackcompose&logoColor=white)](#界面)
[![minSdk](https://img.shields.io/badge/minSdk-29-blue)](app/build.gradle)
[![Version](https://img.shields.io/badge/versionCode-64-orange)](app/build.gradle)
[![License](https://img.shields.io/badge/license-MIT-05A14E)](LICENSE)

*基于 [kooritea/fcmfix](https://github.com/kooritea/fcmfix) · 参考 [FCMFix ColorOS](https://github.com/Artifical0/fcmfix-oneplus15-coloros16) · 独立签名维护*

</div>

---

## 目录

- [这是什么](#这是什么)
- [问题背景：FCM 推送为什么断](#问题背景fcm-推送为什么断)
- [工作原理](#工作原理)
- [信任模型](#信任模型)
- [界面](#界面)
- [一键开启通知](#一键开启通知)
- [兼容性与降级设计](#兼容性与降级设计)
- [构建](#构建)
- [安装](#安装)
- [排障](#排障)
- [与上游 / ColorOS 版对比](#与上游--coloros-版对比)
- [参考引用](#参考引用)
- [致谢与许可](#致谢与许可)

---

## 这是什么

这是一个 **[kooritea/fcmfix](https://github.com/kooritea/fcmfix)（v53）** 的增强 fork，在一加 15 / OxygenOS 16（Android 16）上开发验证。相对上游的三组增量：

| 增量 | 内容 |
|---|---|
| **Hook 扩展** | 从 [FCMFix ColorOS](https://github.com/Artifical0/fcmfix-oneplus15-coloros16) 移植 **7 组 oplus 启动闸门旁路**（上游只旁路 1 个点），覆盖 ColorOS/OxygenOS 16 迁移后的全部拦截位置；并移植其 **GMS 侧修复**（Google 服务联网策略、Doze 白名单、电池封网）与 **Hans 冻结窗口**（场景冻结 / cgroup 快速冻结 / 后台任务 / Osense 场景代理），system_server 内共 **23 组** hook，另有一组运行在 `com.oplus.battery` 进程；自动放行的 `FcmPackages` 应用扫描一并移植 |
| **诊断后端** | 移植完整自检栈：FCM 连接 sock_diag 监测、hook 组状态上报（含**命中计数 / 回调异常 / 加载版本**）、`FCM trusted sender` 投递日志、推送/事件时间线、Root 报告导出 |
| **UI 重写** | Jetpack Compose + Material 3 全新界面（状态 / 应用 / 时间线 / 设置四页），动态取色，**自动放行开关**与**一键开启通知** |

上游的推送修复逻辑、配置契约（远程配置键与热更新广播）**保持原样**；本分支使用独立签名（`CN=uuapi Personal Android Signing`），与官方发布版相互区分、无法互相覆盖安装。

> 适用环境：需要 **Root + LSPosed**（libxposed API 100+，构建目标 102）。
> 已在一加 15（PLK110，OxygenOS 16 / Android 16）与 OnePlus 平板（OPD2415，OxygenOS 16.0.10.600 / Android 16，SDK 36）实测；国行 ColorOS 16/17 的闸门签名来自 [ColorOS 版](https://github.com/Artifical0/fcmfix-oneplus15-coloros16)在 PLK110 国行固件上的核对，OPD2415 上七组签名与之一致，国际版类名差异会以 `hook error` 日志显式暴露并保持系统原行为。

---

## 问题背景：FCM 推送为什么断

FCM 的正常链路是一条由 Google 维护的长连接推送管道：

```mermaid
flowchart TB
    APP[应用服务器] --> FCM[Google FCM 云端]
    FCM -- "MTalk 长连接<br/>5228–5230（443 回退）" --> GMS[Google Play 服务]
    GMS -- "c2dm RECEIVE 广播" --> AMS["system_server<br/>BroadcastQueue"]
    AMS -- "唤醒 / 投递" --> TARGET[目标应用进程]
    TARGET --> NOTIF[系统通知]
```

在 OxygenOS 16 上，这条链路有三个已被证实会断掉的环节（本分支开发过程中的实机分析）：

**① stopped 态广播丢弃**（AOSP 层）。
应用被划掉或强停后进入 stopped 状态，GMS 发出的广播不带 `FLAG_INCLUDE_STOPPED_PACKAGES`，AOSP 直接丢弃并打印 `Failed to broadcast to stopped app`。这是上游 fcmfix 的核心修复点［[1］](#参考引用)。

**② oplus 启动闸门拦截**（厂商层）。
ColorOS/OxygenOS 16 把冷启动拦截从旧的 `shouldPreventSendReceiverReal` 迁移到了一整套新闸门：应用分类、GCM bind、startService、冷启动限制表、云控恶意名单、关联启动计数。上游只旁路了旧路径，ColorOS 版的固件核对文档记录了全部新闸门［[2］](#参考引用)——本分支把它们移植到了上游代码里。

**③ 后台冻结与广播跳过**（用户自装模块层）。
以 [NoActive](https://github.com/Xposed-Modules-Repo/cn.myflv.noactive)（`cn.myflv.noactive` Pro v400）为例，反编译确认其机制为 cgroup freezer（v1/v2）+ `freezeBinder`，并在 opl.us 框架上同时 hook `com.android.server.hans.freeze.HansNativeService`；其广播 hook 对已冻结进程返回 `"Skip broadcast to frozen process"` **直接丢弃广播**，仅当其 `receiveFCM` 开启时对 `.android.c2dm.intent.RECEIVE` 给予 15 秒解冻窗口。**GMS 若被冻结，长连接心跳同样停止**。这类冲突无法靠推送模块单方面解决，需要按状态分工（见下表）。

| 应用状态 | 责任归属 |
|---|---|
| stopped（划掉 / 刚重启） | **本模块** `BroadcastFix` 补 flag 唤醒 |
| 冻结（后台被压制） | 压制模块自身的 FCM 救援（如 NoActive `receiveFCM`），或将其加入白名单 |
| GMS 网络不通（DNS 污染 / 5228–5230 封锁） | 网络层解决（如 bindhosts FCM 白名单），本模块不处理 |

---

## 工作原理

全部 hook 主要运行在 **system_server**（`java_init.list` → `XposedMain.onSystemServerStarting`）；电池的 GMS 封网拦截运行在 `com.oplus.battery` 进程（`onPackageReady`，随 `com.oplus.athena` 进程加载）。按推送链路的干预位置划分：

```mermaid
flowchart TB
    subgraph HOOK["system_server 内的 Hook 链"]
        BF["BroadcastFix<br/>补 FLAG_INCLUDE_STOPPED_PACKAGES<br/>+ appOp 修正 + 记录推送"]
        OSF["OplusStartupFix（本分支新增）<br/>7 组闸门 · trustedDelivery 门控"]
        ASF["AutoStartFix<br/>shouldPreventSendReceiverReal 等 6 处"]
        OPF["OplusProxyFix<br/>Osense shouldProxy 旁路<br/>unfreezeIfNeed 3/4 参自适应<br/>Hans GMS 限制旁路"]
        KN["KeepNotification<br/>阻止停止时清除通知"]
    end
    BF --> OSF --> ASF --> OPF --> KN
```

### Hook 矩阵

| 环节 | 类 | 目标（FQCN#method） | 效果 |
|---|---|---|---|
| stopped 广播 | `BroadcastFix` | `BroadcastController/AMS#broadcastIntentLocked`（API 35+ 新旧路径自适应 + 参数名混淆兜底） | 放行列表内应用的 FCM 广播补 `FLAG_INCLUDE_STOPPED_PACKAGES`，appOp 缺省时补 11 |
| 应用分类闸门 | `OplusStartupFix` | `OplusAppStartupManager$OplusStartupStrategy#isAppClassifyRestricted` | 可信投递 → 返回 false（不限制）；ColorOS 17 的无 Intent 重载被识别并跳过 |
| GCM bind 闸门 | `OplusStartupFix` | `OplusAppStartupManager#isAllowStartFromBindService`（type = `bsgcm` / `system[gcm]`） | 可信投递 → 返回 true |
| startService 闸门 | `OplusStartupFix` | `OplusAppStartupManager#isAllowStartFromStartService` | 同上 |
| 冷启动限制表 | `OplusStartupFix` | `OplusAppStartupManager#validStartProcessFromBroadcast` | 可信投递 → 返回 false |
| 云控恶意名单 | `OplusStartupFix` | `MaliciousRestrictPolicy#shouldPreventBroadcastByMaliciousCheck / …ByService…` | 可信投递 → 返回 false；名单类缺失且固件为“仅 Activity 拦截”变体时标记 `NotApplicable` |
| 关联启动 | `OplusStartupFix` | `OplusLinkStartManager#handleProcessBroadcastStartLocked` | 可信投递 → 返回 false |
| 旧自启动路径 | `AutoStartFix` | `BroadcastQueue(Injector/Impl/ModernStubImpl)#checkApplicationAutoStart` 等 6 处 | 上游原逻辑保留（含 MIUI/HyperOS） |
| 广播代理 | `OplusProxyFix` | `OplusProxyBroadcast#shouldProxy`（8 参） | FCM 广播返回 `NOT_INCLUDE`，不经 Osense 代理 |
| 代理唤醒锁 | `OplusProxyFix` | `OplusProxyWakeLock#unfreezeIfNeed`（3/4 参运行时探测后缓存） | 推送时解冻目标 UID |
| Hans 场景冻结 | `OplusProxyFix` | `HansSceneManager#freeze / freezeDirectlyForSceneCombo / freezeAndTransState / freezeViaSM` | 推送窗口内的 UID 返回 IMPORTANT，不再重新冻结 |
| Hans cgroup 冻结 | `OplusProxyFix` | `HansCGroup#hansFreezeLocked`、`FastFreezeEnter` / `fastFreezeEnter` | 锁屏快速冻结路径同样放行窗口内的 UID |
| Hans 后台任务 | `OplusProxyFix` | `OplusHansManager#checkJobIfRestricted` | 推送后应用调度的 sync / WorkManager 任务不被 Hans 拦 |
| Osense 场景代理 | `OplusProxyFix` | `BroadcastProxyAction#enqueueProxyBroadcastLocked` | 可信 FCM 广播不进入场景代理队列 |
| Hans GMS 限制 | `OplusProxyFix` | `OplusBgSceneManager#registerGmsRestrictObserver / updateGmsRestrict`、`OplusStartupStrategy#isGoogleRestricInfoOn` | 置空 / 返回 false |
| Google 服务联网 | `OplusGoogleServiceFix` | `OplusStartupStrategy#isGoogleRestricInfoOn`、`OAppNetControlService`、`OplusHansConnectivityManager`、夜间联网白名单等 | 保持 GMS/GSF/Play 在线：丢弃禁网规则、补夜间联网白名单、跳过弱信号与深睡断网 |
| Doze 白名单 | `OplusDeviceIdleFix` | `OplusDeviceIdleHelper`、`OplusGoogleRestrictionHelper`、`OplusDeepSleepHelper` | 补回国行 Doze 列表里被删掉的 Google 条目，并放行其闹钟 |
| 电池封网 | `OplusBatteryNetworkFix` | `com.oplus.battery` 进程内的联网策略写入 | 把电池服务在 Google 探测失败后写入的 `POLICY_REJECT_ALL` 改为不限制 |
| 通知保留 | `KeepNotification` | `NotificationManagerService#cancelAllNotificationsInt` | 可选：阻止系统在应用停止时清除已有通知 |

### 信任模型

对闸门的旁路**不是无条件放行**，全部经过与 ColorOS 版一致的 `trustedDelivery` 门控［[2］](#参考引用)：

```mermaid
flowchart LR
    A[广播/服务调用] --> B{Intent 是 FCM action?}
    B -- 否 --> X[不干预]
    B -- 是 --> C{显式目标 ∈ 放行列表?}
    C -- 否 --> X
    C -- 是 --> D{发送方 UID 是<br/>真实 GMS?}
    D -- 否 --> E["拒绝并记 logOnce<br/>FCM rejected: untrusted sender"]
    D -- 是 --> F["旁路闸门<br/>+ 开启 20s FCM 投递窗口"]
```

- **发送方核验**：广播路径读取 `BroadcastRecord.callingUid`；服务路径按 `OplusAttribution` 中经国行固件核对的 **3 张参数位签名表**定位调用方 UID（未知签名 fail-closed 并记 `Unsupported Oplus delivery signature`）——防止恶意应用伪造 GMS 广播为自己解锁启动闸门；
- **动作域限定**：只处理 `FcmTrust` 中的 FCM action 集合（`c2dm.intent.RECEIVE` / `MESSAGING_EVENT` / `INSTANCE_ID_EVENT`）；
- **投递窗口**：可信投递为目标 UID 建立 20 秒窗口（`FcmDeliveryWindow`），供 service 闸门判断“应用自己 bind 自己的 `FirebaseMessagingService`”这类回环场景。

### 与第三方冻结模块共存（可选）
NoActive（`cn.myflv.noactive`）一类冻结模块在 system_server 里把已冻结进程的广播**直接丢弃**，只有它自己的「接收 FCM」开关或 FCM 列表能让它在收到 `c2dm.intent.RECEIVE` 时解冻 15 秒（Pro v400 实测：`u5/f.java` 的 `FCM推送` 分支）。这段逻辑位于它自己的 class loader，本模块无法改动，因此只提供可选检查：

- 设置 → **兼容性 → NoActive 兼容检查**（默认关闭，绝大多数设备不需要）；
- 打开后状态页多一行「第三方冻结模块」：未安装显示正常；已安装则提示去 NoActive 里开启「接收 FCM」或把应用加入其 FCM 列表，避免推送被它静默丢弃。

### FCM Hosts 优选（可选，需 Root）

给**没有代理**的用户准备的兜底：把 `mtalk*.google.com` 固定到实测最优 IP，绕开 DNS 污染和劣质解析。

- 数据源默认 [`fcm-hosts.cagedbird.cn`](https://github.com/cagedbird043/fcm-hosts-next)（每天更新 4 次，12 IPv4 + 12 IPv6），也可在设置里填自己的地址；
- 只接受 `mtalk.google.com` / `alt{1..8}-mtalk` / `mtalk4` / `mtalk-dev` / `mtalk-staging` 这几个域名，其它一律丢弃（防止 hosts 变成流量劫持入口）；
- 生效方式：写入 `/data/adb/fcmfix/hosts` → `mount -o bind` 覆盖 `/system/etc/hosts` → 在 `/data/adb/service.d` 放一个开机脚本保持；关闭时解绑并删除脚本与文件，完全可回滚；
- **代理优先**：检测到 VPN / 系统 HTTP 代理 / fake-ip DNS 时**拒绝启用**，并提示"代理已接管，请在代理里给 `mtalk.google.com` 配 FCM 代理组"；只有"无代理 + 直连不通或被污染"才建议开启。

| 检测结果 | 行为 |
|---|---|
| VPN / HTTP 代理 / fake-ip | ❌ 禁止启用，代理优先 |
| DNS 被污染 | ⚠️ 建议启用 |
| 直连 5228 正常 | ℹ️ 允许但不建议 |
| 直连 5228 失败 | ⚠️ 建议启用 |

### 隐藏桌面图标

设置 → 兼容性 → 隐藏桌面图标。桌面入口是一个 `activity-alias`，隐藏时只禁用这个别名，`MainActivity` 仍然可用；**快捷设置磁贴「FCMFix」是恢复入口**（也可 `adb shell am start -n com.kooritea.fcmfix/.MainActivity`）。

---

## 界面

Jetpack Compose + Material 3 全新实现（参考 ColorOS 版设计语言）：动态取色（Android 12+ 壁纸色板）+ 靛蓝自定义色板（完整暗色）、语义状态色独立于主题、设置风格的分组卡片。底部三 Tab + 全屏设置页 + 应用详情底部弹层。

| 页面 | 内容 |
|---|---|
| **状态** | 顶部结论卡（首项问题或 FCM 连接判定）→ 模块/hook 组状态（生效 / 失配 / 不适用，**失配原因逐条列出**）→ 配置同步 → FCM 连接（sock_diag 实时判定：重传卡死 / 静默超时 / 断线史）→ Google 连通性（5228 / 443 / DNS 污染检测）→ 通知声音（静音 / 音量为 0）→ GMS 联网策略、待机分组、电池优化白名单 → 反馈（复制结果 / Root 导出完整报告） |
| **应用** | 搜索 + 筛选 chips（全部 / 包含 FCM / 已放行 / 需要注意）；**自动放行开关**（放行 + excludeList 排除语义，新装应用自动纳入）；放行开关；每行显示 FCM / 自动放行徽标、待处理问题或最近推送；详情弹层含通知 / 待机分组 / 推送次数 / **推送后平均弹出延迟** / 进程状态 |
| **时间线** | 亮灭屏、深度 Doze、网络切换、FCM 连接变化、推送事件按天分组（sticky header），按类型筛选着色 |
| **设置** | 阻止停止时清除通知、自动放行时开启通知、放行所有包含 FCM 的应用、清除全部放行、导出时打码包名、关于 |

### 诊断后端

应用与 system_server 之间的全部通信都经过 **发送方身份校验**（`BroadcastOptions.setShareIdentityEnabled` + `getSentFromPackage/Uid` 比对），三条信道：

```mermaid
flowchart LR
    subgraph APP["模块应用（Compose）"]
        UI[四页 UI] --> VM[MainViewModel]
    end
    VM -- "远程配置 config<br/>+ update.config 热更新广播" --> HOOK[system_server Hook]
    VM -- "query.status 有序广播<br/>（selfCheck / logs）" --> HOOK
    VM -- "enable.notify 广播" --> HOOK
    HOOK -- "HookStatus + SelfCheck Bundle<br/>（GZIP 日志环）" --> VM
```

- **FCM 连接监测**（`FcmConnectionMonitor`）：netlink `sock_diag` 每 60s 采样（uptime Handler，不唤醒设备），识别 5228–5230 直连与 mtalk.google.com 的 443 回退（地址自学习）；无响应判定 = 连续重传 ≥3 次或 30 分钟无数据；连接更换计“重连”、采样窗口内消失计“断线”；
- **Hook 组状态**（`HookStatus`）：每组闸门安装结果（active / failed: 原因 / skipped: 不适用）逐条上报，失配在状态页可见、`hook error` 同步写入 logcat；同时上报**命中计数**（装了但从未命中会单独提示，可区分"还没收到推送"与"签名不匹配"）、**回调异常次数**（回调在该固件上抛异常时按未干预处理并计数）与**该进程实际加载的 versionCode**（应用更新后未重启会显示"系统框架运行 vX，当前安装 vY"）；
- **模块日志**：状态页「查看模块日志」直接读取各进程的日志环（无需 Root，也不受 logcat 缓冲区限制），可一键复制用于反馈；
- **时间线与推送**：内存环（事件 300 条 / 推送 150 条，重启清空）+ `PushRecords` LRU（256 应用），不落盘；
- **报告导出**：Root 运行打包在 APK 内的 `collect-report.sh`（只读状态与日志），附自查文本与各进程 GZIP 日志环。

---

## 一键开启通知

部分 FCM 应用安装后通知开关默认关闭——模块投递了推送，通知却弹不出来。通知开关的授权在 system_server 手里，因此模块可以代为开启：

- 应用页横幅：**「N 个放行的应用通知已关闭」→ 点击一键全开**；
- 应用详情弹层：通知关闭时出现「开启通知」行；
- 实现路径：应用发送 `enable.notify` 广播（身份校验）→ system_server 调用 `INotificationManager#setNotificationsEnabledForPackage(pkg, uid, true)`（工作线程）。

**边界**：仅对已放行应用生效；只开不关；Android 14+；应用自身静音的**通知类别（channel）**不会被触碰（状态页以 WARN 提示，需在应用内恢复）。

---

## 兼容性与降级设计

- **签名探测全部 fail-loud**：闸门方法按“方法名 + boolean 返回类型 + 参数形状”枚举匹配；类缺失 → `NoClassDefFoundError`、签名不匹配 → `NoSuchMethodError`，统一记 `hook error <组名>` 并**保持系统原行为**——任何单组失配不影响其他组；
- **运行期同样兜底**：hook 回调在分发层包 try/catch——单个回调在失配固件上抛出异常时只限流记录 `…HookedMethod error in …` 并按未干预处理，不会把异常打进 system_server；
- **签名表显式声明**：`OplusAttribution` 只收录国行 PLK110（ColorOS 16/17）核对过的 3 张签名，未知 OTA 直接拒绝旁路而不是猜测参数位；
- **诊断先于失效**：状态页把每组的实际安装结果摆在明面上，国际版与国行的类名差异可直接从失配详情定位。

**实测**：一加 15 PLK110 / OxygenOS 16（Android 16）——推送修复 + 状态/时间线全链路。

---

## 构建

| 依赖 | 版本 |
|---|---|
| JDK | 17+（CI 与本仓库验证使用 21） |
| Android SDK | platform **36**（build-tools 34/35/37 任一） |
| Gradle | 8.13（wrapper 自带） |
| AGP / Kotlin | 8.13.0 / 2.2.21（+ Compose compiler 插件） |
| libxposed | `api` 102.0.0（compileOnly）· `interface`/`service` 101.0.0 |

```bash
./gradlew assembleDebug        # 产物 app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 同签名 release 包
```

**签名**：CI 与本地构建共用同一把密钥（`~/.android-keys/personal.keystore`）。

本地构建时，在项目根放一个 `keystore.properties`（已 gitignore）：

```properties
storeFile=C:/Users/<你的用户名>/.android-keys/personal.keystore
storePassword=…
keyAlias=personal
keyPassword=…
```

存在时 debug/release 均以该密钥签名；不存在时回退默认 debug 签名。

CI 在构建后通过 [`uuapi/autosign@v1`](https://github.com/uuapi/autosign) 签名，密钥来自仓库 Secrets：

| Secret / 变量 | 内容 |
|---|---|
| `AUTOSIGN_KEYSTORE_BASE64` | keystore 的 Base64 |
| `AUTOSIGN_KEYSTORE_PASSWORD` | 密钥库密码 |
| `AUTOSIGN_KEY_ALIAS` | `personal` |
| `AUTOSIGN_KEY_PASSWORD` | 密钥密码 |
| `SIGNING_CERT_SHA256`（变量） | 产物指纹强制校验，不符即失败 |

证书：`CN=uuapi Personal Android Signing, O=uuapi`（RSA 2048，100 年）
SHA-256：`BC:92:25:AC:F2:31:79:C2:E5:A5:CA:96:79:83:CD:6D:59:57:A9:85:26:CC:C3:CD:19:56:46:81:EC:FD:B6:1C`

> ⚠️ **2026-12-05 更换了签名密钥**，历史 release 与 tag 已全部删除，versionCode 从 1 重新开始。
> 已安装旧版本的用户必须**卸载重装**（模块配置会丢失），无法覆盖升级。

---

## 安装

1. LSPosed 中启用模块，作用域勾选 **系统框架**（可选 **电池**，用于拦截电池服务的 GMS 封网写入），重启手机；框架需实现 libxposed API 101+（LSPosed v2.0.0+ 或其维护分支；v1.9.x 这类只支持 API 100 的框架无法加载本模块）；
2. 打开应用，在「应用」页放行需要推送的应用（或设置中「放行所有包含 FCM 的应用」），确认这些应用**通知已开启**（状态页 FAIL 会提示，横幅可一键开启）；
3. 压制后台的模块（如 NoActive）请确保 **GMS 在其白名单**、并开启其自身的 FCM 救援开关——两个 FCMFix 系模块不要同时启用。

> ⚠️ system_server 级 Hook：安装前请保留进入安全模式或禁用模块的恢复手段；OTA 后 Hook 失配时会保持系统原行为并在状态页显示。

---

## 排障

```bash
# Hook 安装与投递日志
adb logcat -d | grep "\[fcmfix\]"

# stopped 广播是否还被丢弃
adb logcat | grep -iE "Failed to broadcast to stopped|Send Forced Start Broadcast"

# 冻结类压制模块是否在丢广播（NoActive 特征）
adb logcat | grep -iE "Skip broadcast to frozen|FCM推送"
```

优先用**状态页**：hook 组失配、FCM 连接判定、待机分组降级、通知关闭都会直接给出结论与建议；有 Root 时「导出完整报告」包含自查文本 + 各进程模块日志环（不受 logcat 缓冲限制）。

已知限制：部分框架（模拟器上实测 LSPosed v2.0.0）的 hook 侧远程配置有内存缓存，修改放行后系统框架可能读到旧值——状态页「配置同步」会显示不一致，重启手机后恢复；模块侧已把「加载期间到达的更新请求」排队重跑，但框架缓存只能在框架层解决。

---

## 与上游 / ColorOS 版对比

| | [上游 kooritea/fcmfix](https://github.com/kooritea/fcmfix) | [FCMFix ColorOS](https://github.com/Artifical0/fcmfix-oneplus15-coloros16) | **本分支** |
| --- | --- | --- | --- |
| 目标系统 | Android 10–15 通用 | 国行 ColorOS 16/17 | **OxygenOS 16 / ColorOS 16 系**（Android 16 实测） |
| 启动闸门 | 1 处（旧路径） | 7 组 | **7 组（移植）+ 旧路径保留** |
| GMS 侧修复 | ✗ | Google 联网 / Doze / 电池封网 | **同左（三组已移植，23 组 hook）** |
| 诊断 | logcat | 状态/应用/时间线三页 + 报告导出 | **同左 + 命中计数 / 回调异常 / 版本一致性 / 模块日志** |
| 一键开启通知 | ✗ | ✗ | **✓** |
| 自动放行 | ✗ | ✓ | **✓（完整移植，含 excludeList）** |
| libxposed API | 101 | 100+ | **102**（min 101 保持兼容） |
| 界面 | 旧式列表 | Compose M3 | **Compose M3（同设计语言重实现）** |
| 签名 | 官方发布 | 官方发布 | **独立密钥（CN=uuapi Personal Android Signing）** |

---

## 参考引用

1. **kooritea/fcmfix**（上游，MIT）— `Failed to broadcast to stopped app` 问题的原始分析与修复；本仓库的 hook 框架、BroadcastFix、KeepNotification 均源于此。<https://github.com/kooritea/fcmfix>
2. **Artifical0/fcmfix-oneplus15-coloros16**（FCMFix ColorOS，MIT）— ColorOS 16/17 七组启动闸门的发现、`trustedDelivery` 信任模型、`OplusAttribution` 签名表、sock_diag 连接监测与 Compose UI 设计均来自该项目；本仓库在其 v13.2 基础上裁剪移植。<https://github.com/Artifical0/fcmfix-oneplus15-coloros16> · 固件核对：<https://github.com/Artifical0/fcmfix-oneplus15-coloros16/blob/master/docs/firmware-notes.md> · 模块仓库：<https://github.com/Xposed-Modules-Repo/io.github.artifical0.fcmfix.coloros>
3. **NoActive**（`cn.myflv.noactive`）— 墓碑冻结模块；本仓库在开发中对其 Pro v400 反编译确认了 cgroup freezer + `freezeBinder` 机制与 `"Skip broadcast to frozen process"` 广播丢弃行为，以及 `receiveFCM` 的 15 秒解冻窗口（[问题背景](#问题背景fcm-推送为什么断)）。<https://github.com/Xposed-Modules-Repo/cn.myflv.noactive> · <https://app.myflv.cn>
4. **libxposed 现代 API** — 模块基于 `io.github.libxposed:api`（本分支升至 102）。<https://github.com/libxposed/api> · <https://github.com/libxposed/service>
5. **LSPosed** — 运行容器与远程配置 / 作用域服务。<https://github.com/LSPosed/LSPosed>
6. **AOSP `FLAG_INCLUDE_STOPPED_PACKAGES`** — stopped 包广播语义。<https://developer.android.com/reference/android/content/Intent#FLAG_INCLUDE_STOPPED_PACKAGES>
7. **dontkillmyapp.com** — 厂商后台管控行为汇总（Oplus 部分）。<https://dontkillmyapp.com/oppo>

---

## 致谢与许可

- [kooritea](https://github.com/kooritea) 的上游 fcmfix 与 [ByteJuno（Artifical0）](https://github.com/Artifical0) 的 ColorOS 版是本分支的全部技术来源，深表感谢；
- 本分支遵循上游与 ColorOS 版的 **[MIT License](LICENSE)** 修改与分发；
- 分支维护：[uuapi/fcmfix](https://github.com/uuapi/fcmfix)。推送修复逻辑向上游对齐，闸门与诊断逻辑向 ColorOS 版对齐，差异均以注释标明出处。
