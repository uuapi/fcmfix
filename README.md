<div align="center">

# fcmfix · OxygenOS / ColorOS 16 增强版

**让 FCM 唤醒已停止的应用 · 穿透 oplus 七组启动闸门 · 带诊断闭环的 Material 3 界面**

[![CI](https://github.com/uuapi/fcmfix/actions/workflows/android.yml/badge.svg)](https://github.com/uuapi/fcmfix/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/uuapi/fcmfix?color=4338CA&label=release)](https://github.com/uuapi/fcmfix/releases)
[![Platform](https://img.shields.io/badge/platform-Android%2012%2B-3DDC84?logo=android&logoColor=white)](#兼容性)
[![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-4338CA?logo=x)](#构建)
[![UI](https://img.shields.io/badge/UI-ApkUiKit%200.12%20%2B%20Compose-7F52FF?logo=jetpackcompose&logoColor=white)](#界面)
[![Tests](https://img.shields.io/badge/tests-168%20passing-05A14E)](app/src/test)
[![minSdk](https://img.shields.io/badge/minSdk-31-blue)](app/build.gradle)
[![License](https://img.shields.io/badge/license-MIT-05A14E)](LICENSE)

*基于 [kooritea/fcmfix](https://github.com/kooritea/fcmfix) · 闸门与诊断移植自 [FCMFix ColorOS](https://github.com/ByteJuno/fcmfix-coloros) · 独立签名维护*

</div>

---

## 目录

- [三分钟上手](#三分钟上手)
- [这是什么](#这是什么)
- [问题背景：FCM 推送为什么断](#问题背景fcm-推送为什么断)
- [工作原理](#工作原理)
  - [Hook 矩阵](#hook-矩阵)
  - [信任模型](#信任模型)
- [诊断体系](#诊断体系)
  - [六类自动判定](#六类自动判定)
  - [诊断信道](#诊断信道)
- [界面](#界面)
- [可选功能](#可选功能)
  - [FCM Hosts 优选](#fcm-hosts-优选需-root)
  - [隐藏桌面图标与磁贴](#隐藏桌面图标与磁贴)
  - [配置备份](#配置备份)
  - [软重启系统框架](#软重启系统框架)
- [兼容性与降级设计](#兼容性与降级设计)
- [工程与质量](#工程与质量)
- [构建](#构建)
- [发布到 LSPosed 仓库](#发布到-lsposed-仓库)
- [卸载与还原](#卸载与还原)
- [安装](#安装)
- [排障](#排障)
- [与上游 / ColorOS 版对比](#与上游--coloros-版对比)
- [参考引用](#参考引用)
- [致谢与许可](#致谢与许可)

---

## 三分钟上手

| 步骤 | 操作 | 完成标志 |
|---|---|---|
| 1 | LSPosed 中启用模块，作用域勾选 **系统框架**（可选 **电池**） | 状态页「模块」显示 **已激活** |
| 2 | 重启手机 | 状态页「系统框架 Hook」显示全部 hook 组（共 29 组；ColorOS 16 固件上为 **28 项生效 + 1 项不适用**，开启自适应 Wi-Fi 心跳后同样计入） |
| 3 | 应用页放行需要的应用，或设置里打开 **自动放行** | 状态页「放行应用」大于 0 |

之后状态页顶部的结论卡会告诉你**还差什么**——没有推送时，它会指出是连接、DNS、通知声音还是应用自身的问题。

> 需要 **Root + LSPosed**（框架需实现 libxposed API 101+；只支持 API 100 的旧框架无法加载本模块）。

---

## 这是什么

[kooritea/fcmfix](https://github.com/kooritea/fcmfix)（v53）的增强 fork，在一加 15 / OxygenOS 16 与 OnePlus 平板（OxygenOS 16.0.10.600 / Android 16）上开发并实测。相对上游的三组增量：

| 增量 | 内容 |
|---|---|
| **Hook 扩展** | 移植 ColorOS 版的 **7 组 oplus 启动闸门旁路**（上游只旁路 1 个旧路径），覆盖 ColorOS/OxygenOS 16 迁移后的全部拦截位置；同时移植其 **GMS 侧修复**（联网策略、Doze 白名单、电池封网）与 **Hans 冻结窗口**（场景冻结 / cgroup 快速冻结 / 后台任务 / Osense 场景代理）。system_server 内共 **29 组** hook（含自适应 Wi-Fi 心跳的两组，默认关闭时只做判定不做调整），另有 4 组运行在 `com.oplus.battery`；对设备有持久影响的动作（通知开关、解除 GMS 停止、hosts 挂载清理）集中在 `DeviceRestore`，便于逐个审查 |
| **诊断体系** | FCM 连接 sock_diag 监测、Google 连通性（代理感知）、通知声音、推送→通知延迟、通知渠道静音、hosts 归属检测、hook 组状态（命中计数 / 回调异常 / 加载版本）、事件时间线、Root 报告导出 |
| **界面重写** | Jetpack Compose + Material 3（状态 / 应用 / 时间线 / 设置四页），动态取色、宽屏限宽、快捷设置磁贴、隐藏桌面图标；中英文界面跟随系统语言（覆盖界面、状态诊断、时间线与通知） |

上游的推送修复逻辑与配置契约（远程配置键 + 热更新广播）**保持原样**。本分支使用独立签名 `CN=uuapi Personal Android Signing`，与官方发布版相互区分、无法互相覆盖安装。

> 国行 ColorOS 16/17 的闸门签名来自 [ColorOS 版](https://github.com/ByteJuno/fcmfix-coloros)在 PLK110 国行固件上的核对；OPD2415 上七组签名与之一致。国际版类名差异会以 `hook error` 日志显式暴露，并**保持系统原行为**。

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

在 OxygenOS 16 上，这条链路有四个已被实机证实会断掉的环节：

**① stopped 态广播丢弃**（AOSP 层）
应用被划掉或强停后进入 stopped 状态，GMS 发出的广播不带 `FLAG_INCLUDE_STOPPED_PACKAGES`，AOSP 直接丢弃并打印 `Failed to broadcast to stopped app`。这是上游 fcmfix 的核心修复点［[1］](#参考引用)。

**② oplus 启动闸门拦截**（厂商层）
ColorOS/OxygenOS 16 把冷启动拦截从旧的 `shouldPreventSendReceiverReal` 迁移到一整套新闸门：应用分类、GCM bind、startService、冷启动限制表、云控恶意名单、关联启动计数。上游只旁路了旧路径，ColorOS 版的固件核对文档记录了全部新闸门［[2］](#参考引用)。

**③ 后台冻结与广播跳过**（用户自装模块层）
以 [NoActive](https://github.com/Xposed-Modules-Repo/cn.myflv.noactive)（Pro v400）为例：cgroup freezer（v1/v2）+ `freezeBinder`，并 hook `HansNativeService`；其广播 hook 对已冻结进程返回 `"Skip broadcast to frozen process"` **直接丢弃广播**，仅当 `receiveFCM` 开启时对 `.android.c2dm.intent.RECEIVE` 给 15 秒解冻窗口。**GMS 若被冻结，长连接心跳同样停止**。

**④ 网络层拿不到 Firebase token**
代理/DNS 只让 5228 通、443 不通时，GMS 拿不到 Firebase token，推送**根本不会下发**——此时模块日志里既没有 `FCM rejected` 也没有 `FCM trusted sender`，因为消息压根没到设备。

| 症状 | 责任归属 |
|---|---|
| stopped（划掉 / 刚重启） | **本模块** `BroadcastFix` 补 flag 唤醒 |
| 冻结（后台被压制） | 压制模块自身的 FCM 救援（如 NoActive `receiveFCM`），或将其加入白名单 |
| GMS 网络不通（DNS 污染 / 5228 封禁） | 网络层解决（代理，或本模块的 FCM Hosts 优选） |
| 一条推送都收不到，且 GMS 被"强制停止"过 | **没有任何广播能到达 stopped 的应用**，链路在第一步就断。模块会在开机与每次自查时自动解除该状态（设置 → 兼容性可关闭）；状态页会顶格显示「GMS 处于「已停止」状态」 |
| 443 不通（拿不到 token） | 网络层解决；状态页「Google 连通性」会直接指出 |

---

## 工作原理

全部 hook 主要运行在 **system_server**（`java_init.list` → `XposedMain.onSystemServerStarting`）；电池的 GMS 封网拦截运行在 `com.oplus.battery` 进程（`onPackageReady`，随 `com.oplus.athena` 进程加载）。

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
| 应用分类闸门 | `OplusStartupFix` | `OplusAppStartupManager$OplusStartupStrategy#isAppClassifyRestricted` | 可信投递 → 返回 false；ColorOS 17 的无 Intent 重载被识别并跳过 |
| GCM bind 闸门 | `OplusStartupFix` | `OplusAppStartupManager#isAllowStartFromBindService`（type = `bsgcm` / `system[gcm]`） | 可信投递 → 返回 true |
| startService 闸门 | `OplusStartupFix` | `OplusAppStartupManager#isAllowStartFromStartService` | 同上 |
| 冷启动限制表 | `OplusStartupFix` | `OplusAppStartupManager#validStartProcessFromBroadcast` | 可信投递 → 返回 false |
| 云控恶意名单 | `OplusStartupFix` | `MaliciousRestrictPolicy#shouldPreventBroadcastByMaliciousCheck / …ByService…` | 可信投递 → 返回 false；固件为"仅 Activity 拦截"变体时标记 `NotApplicable` |
| 关联启动 | `OplusStartupFix` | `OplusLinkStartManager#handleProcessBroadcastStartLocked` | 可信投递 → 返回 false |
| 旧自启动路径 | `AutoStartFix` | `BroadcastQueue(Injector/Impl/ModernStubImpl)#checkApplicationAutoStart` 等 6 处 | 上游原逻辑保留（含 MIUI/HyperOS） |
| 广播代理 | `OplusProxyFix` | `OplusProxyBroadcast#shouldProxy`（8 参） | FCM 广播返回 `NOT_INCLUDE`，不经 Osense 代理 |
| 代理唤醒锁 | `OplusProxyFix` | `OplusProxyWakeLock#unfreezeIfNeed`（3/4 参运行时探测后缓存） | 推送时解冻目标 UID |
| Hans 场景冻结 | `OplusProxyFix` | `HansSceneManager#freeze / freezeDirectlyForSceneCombo / freezeAndTransState / freezeViaSM` | 推送窗口内的 UID 返回 IMPORTANT |
| Hans cgroup 冻结 | `OplusProxyFix` | `HansCGroup#hansFreezeLocked`、`FastFreezeEnter` / `fastFreezeEnter` | 锁屏快速冻结路径同样放行窗口内 UID |
| Hans 后台任务 | `OplusProxyFix` | `OplusHansManager#checkJobIfRestricted` | 推送后应用的 sync / WorkManager 任务不被拦 |
| Osense 场景代理 | `OplusProxyFix` | `BroadcastProxyAction#enqueueProxyBroadcastLocked` | 可信 FCM 广播不进入场景代理队列 |
| Hans GMS 限制 | `OplusProxyFix` | `OplusBgSceneManager#registerGmsRestrictObserver / updateGmsRestrict`、`OplusStartupStrategy#isGoogleRestricInfoOn` | 置空 / 返回 false |
| Google 服务联网 | `OplusGoogleServiceFix` | `OplusStartupStrategy#isGoogleRestricInfoOn`、`OAppNetControlService`、`OplusHansConnectivityManager`、夜间联网白名单 | 保持 GMS/GSF/Play 在线：丢弃禁网规则、补夜间联网白名单、跳过弱信号与深睡断网 |
| Doze 白名单 | `OplusDeviceIdleFix` | `OplusDeviceIdleHelper`、`OplusGoogleRestrictionHelper`、`OplusDeepSleepHelper` | 补回国行 Doze 列表里被删掉的 Google 条目，并放行其闹钟 |
| 电池封网 | `OplusBatteryNetworkFix` | `com.oplus.battery` 进程内的联网策略写入 | 把电池服务在 Google 探测失败后写入的 `POLICY_REJECT_ALL` 改为不限制 |
| 通知保留 | `KeepNotification` | `NotificationManagerService#cancelAllNotificationsInt` | 可选：阻止系统在应用停止时清除已有通知 |

### 信任模型

闸门旁路**不是无条件放行**，全部经过与 ColorOS 版一致的 `trustedDelivery` 门控［[2］](#参考引用)：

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
- **stopped 广播那条路径也核验发送方**：`BroadcastFix` 补 `FLAG_INCLUDE_STOPPED_PACKAGES` 是无条件的上游修复（只影响投递），但随之而来的解冻与"推送计数"要看 `broadcastIntentLocked` 的 `callerApp.uid` 是否 GMS。否则任意应用只要发一条 action 为 `c2dm.intent.RECEIVE`、显式指向白名单包的广播，就能反复给那个包开冻结豁免、并把伪造的"推送"塞进延迟统计。固件把 `callerApp` 放在读不到的形状时保留旧行为（投递优先）并在日志里记一次 `sender unattributed`；
- **动作域限定**：只处理 `FcmTrust` 中的 FCM action 集合（`c2dm.intent.RECEIVE` / `MESSAGING_EVENT` / `INSTANCE_ID_EVENT`）；
- **投递窗口**：可信投递为目标 UID 建立 20 秒窗口（`FcmDeliveryWindow`），供 service 闸门判断"应用自己 bind 自己的 `FirebaseMessagingService`"这类回环场景。
- **例外：MIUI/HyperOS 兼容 hook 不走这套门控**。`AutoStartFix` 里 `BroadcastQueueModernStubImpl` / `AutoStartManagerServiceStubImpl` 两处只判断"目标在放行列表"就放行（上游保留的妥协，FCM action 判定被注释掉），在 Oplus 固件上这些类不存在、不会安装；如果你在 MIUI 上用，请知道它的放行面比本表描述的更宽。

---

## 诊断体系

这个模块的核心主张：**推送没来的时候，要能立刻说清是哪一段断了**，而不是只留一句"没收到"。

### 六类自动判定

| 判定 | 数据来源 | 能回答的问题 |
|---|---|---|
| **FCM 连接** | netlink `sock_diag` 每 60s 采样（uptime Handler，不唤醒设备） | 长连接是否在？重传卡死？断线前发生了什么？ |
| **Google 连通性** | 5228 / 443（TLS 握手）/ DNS 三项探测，**代理与 TUN 感知**（含 root 模块的 TUN 接口） | 是 DNS 被污染、443 不通，还是代理/TUN 已接管？ |
| **通知声音** | 铃声模式、通知流音量、是否静音 | 手机静音了吗？音量是 0 吗？ |
| **推送 → 通知延迟** | 推送与通知按应用先进先出配对（5 分钟窗口，取中位数） | 应用处理慢，还是根本没弹？ |
| **通知渠道静音** | 逐应用读取 `NotificationChannel` 的 importance | 哪个渠道被设成静音了？（直接指到名字） |
| **收到推送但没通知** | 推送次数 vs 通知次数 | 消息到了应用却没弹，问题在应用侧 |

配套的时间线把亮灭屏、深度 Doze、网络切换、FCM 连接变化、推送事件按天分组；同一应用 1 分钟内的连续推送会合并为一条并标出次数与时间范围（如 `推送 → com.android.chrome ×5（01:31:45–01:32:56）`），避免高频推送淹没连接事件；**断线事件会自动归因**：

```
FCM 断线（21:40:57 时还在线，此前已连接 12 分钟），断线前 12 秒 熄屏
FCM 断线（…），断线前 1 分钟内没有亮灭屏或网络变化
```

### 诊断信道

应用与 system_server 之间的全部通信都经过**发送方身份校验**（`BroadcastOptions.setShareIdentityEnabled` + `getSentFromPackage/Uid` 比对）：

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

- **Hook 组状态**（`HookStatus`）：每组闸门的安装结果（active / failed: 原因 / skipped: 不适用）逐条上报；同时上报**命中计数**（区分"还没收到推送"与"签名不匹配"）、**回调异常次数**、**该进程实际加载的 versionCode**（应用更新后未重启会显示"系统框架运行 vX，当前安装 vY"）；
- **配置同步**：不只比对放行数量，还比对 `keepNotifications` 等开关（位掩码 `check.configFlags`），避免"显示已同步但其实没生效"；
- **模块日志**：状态页「查看模块日志」直接读取各进程的日志环（无需 Root，不受 logcat 缓冲区限制）；
- **时间线与推送**：内存环（事件 300 条 / 推送 150 条，重启清空）+ `PushRecords` LRU（256 应用），不落盘；
- **报告导出**：Root 运行打包在 APK 内的 `collect-report.sh`（只读状态与日志），附自查文本与各进程 GZIP 日志环；失败时会区分"没有 Root"与"脚本执行失败"。

---

## 界面

Jetpack Compose + **ApkUiKit 0.12.0** 打底，参考 FinaSU 的外观体系：**皮肤**（组件语言）、**首页布局**、**调色板**与**悬浮底栏**是相互独立的维度，全部在底栏「设置 → 外观与配色」里切换并持久化、实时生效。底栏共四项：**状态 / 应用 / 时间线 / 设置**，设置不再占用顶部按钮或独立全屏页。

**皮肤（ApkUiKit 0.12.0 四套）**

| 皮肤 | 实现 | 特征 |
|---|---|---|
| **COUI**（默认） | **真 COUI-Kit 库**（`coui-material3` + `coui-icons`） | 卡片圆角用库的 `CouiShape` 连续曲率、列表行是库的 `Item`/`Divider`、开关是库的胶囊 `Switch`、按钮是 `Button`（Primary/Secondary）、排版是 `CouiTextKind`；手机布局在 Android 14+ 默认用库的悬浮 `NavigationBar`（正文作背景源 + `CouiFloatingRenderer` 玻璃材质，渲染器创建失败自动回退自绘胶囊栏） |
| **MIUIX** | **真 Miuix 库**（`miuix-ui` / `miuix-preference` / `miuix-icons`） | 真实 `BasicComponent`、`Switch`、`Button`、`Card`、`WindowBottomSheet`、`WindowDialog` 与 `WindowDropdownPopup` |
| **Mochi** | **Mochi Compose 0.5.0** | iOS 26 液态玻璃材质、Expressive 动效、`MochiSheet` / `MochiDialog` / `MochiListCard` |
| **Material** | 原生 M3 组件 | 16dp 圆角、无额外装饰 |

**首页布局（状态页五选一，下拉框选择并带缩略预览，保留 FinaSU 的英文名）**：`CircleUI`（状态环 + 横向指标对）、`GridUI`（左状态卡 + 右双计数卡的双列网格）、`FocusUI`（四块信息瓦片，宽屏自动 2×2）、`DashboardUI`（宽幅横幅 + 2×2 指标瓦片）、`StatsUI`（大字号计数 + 分组检查进度条）。「外观与配色」子页里的皮肤、首页布局、配色模式、调色板样式、颜色规格与对比度全部是 FinaSU `SegmentedDropdownItem` 式的下拉行：左侧标题与说明，右侧当前值；菜单**锚定到右侧当前值**展开（带勾选标记与主色文字），不会跳回整行左侧。页面另有「首页内容（所有布局共用）」分组：可独立开关**指标与连接概览、分组检查详情、检测时间说明、反馈与日志入口**，结论卡始终保留，五种首页布局同时生效（对应 FinaSU 的 `HomeDisplaySettings`）。首页关键数字（放行应用、通过检查、推送计数等）变化时使用 `MorphDigits` 逐位滑动；时间线与 StatsUI 在存在事件时显示 `WaveChart` 轻量波线图（按小时分布，带渐变填充）。

**调色板（MaterialKolor）**：7 种配色模式（跟随系统 / 浅色 / 深色 / 壁纸取色 × 3 / AMOLED 纯黑）、15 个主色种子、9 种调色板样式（`TonalSpot` / `Neutral` / `Vibrant` / `Expressive` / `Rainbow` / `FruitSalad` / `Monochrome` / `Fidelity` / `Content`，保留 Material 原始名称）、`MD3 2021` 与 `M3e 2025` 两版颜色规范、`Standard` / `Medium` / `High` 三档对比度；错误色固定为语义红、AMOLED 纯黑模式压平整块中性表面。四套皮肤共用这套配色。

**悬浮底栏（FinaSU 式）**：72dp 胶囊 + 滑动选中指示器（`secondaryContainer` 选中态）。默认是与 FinaSU 一致的**干净实底胶囊**（`surfaceContainerHigh`，无遮罩、无额外玻璃膜、无阴影）；打开「磨砂玻璃」开关后才切换为实时模糊的磨砂面板（Android 13+ 用 Liquid 重霜模糊 + 玻璃膜/顶部高光/镜面光斑/内发光/1px 描边，低版本降级半透明膜），并让指示器轻微膨胀。**页面上滑时底栏自动隐藏，下滑、回到顶部或切换页签时滑回**（与 FinaSU 的 swipe-hide 一致，仅在正文真实滚动时触发）。COUI 皮肤 Android 14+ 在默认（未开磨砂）时继续用真 COUI 悬浮 `NavigationBar`。四套皮肤统一由 `ApkUiKitTheme` 提供 Provider 与色板；`FcmFixTheme` 只把共享外观转为 `ApkUiKit` 模型（`toApkUiKit()`），并额外保留 FCMFix 的首页布局与玻璃底栏开关。`Application.onCreate()` 仍调用一次 `Coui.initialize(defaultStyle = CouiMaterial3Style())`，COUI 组件跟随应用的 Material 配色与深浅色。语义状态色独立于主题、**宽屏内容限宽 900dp 居中**、宽屏用左侧导航栏；底部四 Tab（状态 / 应用 / 时间线 / 设置）+ 外观与配色子页 + 应用详情底部弹层。

**ApkUiKit 0.12.0 重构接入**：FCMFix 不再保留与库重复的视图实现，直接复用 ApkUiKit 的皮肤组件与交互语义——

- **外观与配色**：主色选择升级为 0.12.0 的 `StyleColorPicker`（HSV 饱和度/明度面板 + 色相滑杆 + 15 个 `KeyColors` 预设；拖动/点选任意主色会自动退出壁纸取色模式，立即生效）；皮肤/布局/配色/调色板/颜色规格/对比度均为 `FolkDropdownRow`，首页内容开关与磨砂底栏为 `SettingsSwitchRow`，恢复默认与设置动作使用 `SettingsActionRow`，设置分类网格映射到库的 `SettingsCategoryGrid`。
- **导航与反馈**：手写悬浮胶囊栏替换为 `FloatingCapsuleBar`（保留 FinaSU 式默认干净实底 / 磨砂切换、角标与滑动指示器）；底部 Snackbar 替换为 `ToastHost`（`rememberToastHostState` + `success` 等语气）；`RecheckButton` 使用 `StyleButton(loading=…)`；应用详情、Hosts 数据源编辑使用 `StyleBottomSheet`；破坏性确认（重启系统框架、清除全部放行等）使用 `ConfirmDialog`。
- **列表与输入**：应用搜索使用 `StyleSearchField`，筛选胶囊使用 `StyleChip`，下拉刷新使用 `ApkUiPullRefresh`，通知被关闭提醒使用 `ApkUiNotice`，应用占位图标使用 `ApkUiAvatar`；分组卡片、分割线、标题、状态标签、空状态、`MorphDigits` 数字滚动与 `PageColumn` 全部改为库实现，不再在 `Components.kt` 中维护副本。
- **主题迁移**：包名 `com.uuapi.uikit` → `com.uuapi.apkuikit`，`UiStyle` → `ApkUiStyle`，`UiKitTheme` → `ApkUiKitTheme`，`LocalUiStyle` → `LocalApkUiStyle`；FCMFix 自己的 `AppearanceSettings` 继续保存首页布局、玻璃底栏与首页内容开关，并通过 `toApkUiKit()` 映射到库外观模型。

**中英文界面**：界面文案、状态判定、自查报告、时间线事件与系统通知都通过同一套 `L10n` 文案表跟随系统语言（简体中文 / English），英文模式下 `FcmFix` 的页面、诊断结论和提示与中文一一对应；中文仍是源码文案与单元测试基准，不改变现有行为。

**设置中心（FinaSU 式）**：设置 Tab 首页是 4 列分类网格（外观 / 推送 / 放行 / 兼容 / 网络 / 备份 / 关于），每个分类进入独立子页并带顶部返回箭头，页面底部附「常用」卡片（外观与配色、导出配置、重启系统框架）；长列表不再一屏堆到底。列表行、分类方块与卡片统一为 FinaSU 式按压反馈（按下 0.97 缩放 + 轻微触感，释放回弹），不再铺满大水波纹。应用页与时间线页的空状态升级为「图标 + 标题 + 说明 + 操作按钮」，筛选或搜索变化时自动回到列表顶部。反馈卡与 FocusUI 操作瓦片共用 `ActionBottomSheet`（大号 tonal 图标：复制结果 / 导出报告 / 模块日志）；全新安装首次启动显示可跳过的四页 `FirstRunGuide`（模块启用 → 放行应用 → 个性化），已安装用户升级后不打扰。

**检测与刷新**：状态页与时间线顶栏是带文字的「重新检测」按钮（检测中显示转圈与「检测中…」）——点击后立即向系统框架重查一次，成功会提示「重新检测完成 · 结果已更新于 HH:mm:ss」，未接通模块/正在检测也会明确说明原因；标题下方实时显示「上次检测 刚刚 · 每 60 秒自动更新」，页内说明行还会写明自动检测频率与手动入口，功能是否生效一眼可见（下拉刷新与每 60 秒静默刷新照常保留）。

| 页面 | 内容 |
|---|---|
| **状态** | 顶部结论卡 → 模块 / hook 组状态（生效 / 失配 / 不适用，**失配原因逐条列出**）→ 配置同步 → FCM 连接 → Google 连通性 → 通知声音 → 收到推送但没有通知 → GMS 联网策略 / 待机分组 / 电池白名单 → 分身与多用户（有次要用户或分身时）→ 反馈（复制结果 / 导出完整报告 / 查看模块日志） |
| **应用** | 标题副行显示「已放行 / 总数 / 含 FCM / 需处理」；搜索 + 筛选 chips（全部 / 包含 FCM / 已放行 / 需要注意，带计数）；**自动放行开关**（放行 + excludeList 排除语义）；通知被关闭时的顶部提醒卡；每行显示 FCM / 自动放行徽标、**语义状态标签**（正常 / 注意 / 异常 / 无法检测）与待处理问题或最近推送；空状态提供清除搜索 / 查看全部 / 重新扫描出口；详情弹层含通知、被静音的渠道、待机分组、推送次数、**平均弹出延迟**、进程状态 |
| **时间线** | 亮灭屏、深度 Doze、网络切换、FCM 连接变化、推送事件按天分组，顶部按类型**单选筛选**（全部 / FCM 连接 / 网络 / 亮灭屏与 Doze / 推送，带条数），每天标题显示条数；无事件或系统框架未响应时显示带「重新检测 / 查看全部事件」出口的空状态 |
| **设置** | 底栏第四项，FinaSU 式分类网格 + 子页：**外观**（外观与配色子页 / 隐藏桌面图标）、**推送**（通知保留 / 自动开启通知 / FCM 未响应时提醒）、**放行**（全部放行 / 清除全部）、**兼容**（自动解除 GMS 停止 / 自适应 Wi-Fi 心跳 / 固定待机分组 / 撤销已开通知 / 重启系统框架）、**网络**（FCM Hosts）、**备份**（导出 / 导入配置 / 打码包名）、**关于**（版本 / 系统版本确认 / 项目主页）；首页另有常用卡片 |

---

## 可选功能

### FCM Hosts 优选（需 Root）

给**没有代理**的用户准备的兜底：把 `mtalk*.google.com` 固定到实测最优 IP，绕开 DNS 污染。

- 数据源默认 [`fcm-hosts.cagedbird.cn`](https://github.com/cagedbird043/fcm-hosts-next)（每天更新 4 次，12 IPv4 + 12 IPv6），也可在设置里填自己的地址（`HostsUrl` 校验：**仅 https**、ASCII、真实主机名、≤512 字符，http 直接拒绝——这份列表会通过 root bind mount 决定 `mtalk.google.com` 的解析结果，明文源等于让路径上任何人接管推送，何况 targetSdk 34 下 cleartext 本来就被系统阻断）；
- 只接受 `mtalk.google.com` / `alt{1..8}-mtalk` / `mtalk4` / `mtalk-dev` / `mtalk-staging` 这几个域名，其它一律丢弃（防止 hosts 变成流量劫持入口）；
- 生效方式：写入 `/data/adb/fcmfix/hosts` → `mount -o bind` 覆盖 `/system/etc/hosts` → 在 `/data/adb/service.d` 放一个开机脚本保持；关闭时解绑并删除脚本与文件，完全可回滚；
- **卸载自清理**：开机脚本每次启动先确认模块仍安装（`pm path com.uuapi.fcmfix`），测到已卸载就删掉自己和 `/data/adb/fcmfix`，不会把 bind mount 与残留脚本留在设备上（卸载时应用已经没有 su，没法自己回收）；
- **代理优先，并且点名**：检测到 VPN / TUN 接口 / 系统 HTTP 代理 / fake-ip 时**拒绝启用**，提示会写明是哪一个——`Surfing`（GitMetaio/Surfing 是 **Magisk/KernelSU 模块**，跑 Clash/mihomo，靠模块目录 + TUN 接口识别，不是 App）、`Clash`、`sing-box`、`SagerNet`、`NekoBox`、`v2rayNG`、`Shadowsocks`（App 形态靠包名关键字匹配：id 会随版本/fork 变，写死 id 反而永远匹配不上；只装不运行不算"正在用"）；
- **hosts 归属检测（含 bindhosts v2）**：见下；若 bindhosts 接管且 live hosts 已包含 mtalk 条目，状态页直接显示为预期方案（无需再开本模块 hosts），缺少条目时则提示去 bindhosts 启用 FCM 源。

### hosts 冲突：bindhosts / 去广告模块

同一个 `/system/etc/hosts` 只能有一个 bind mount，**后挂的赢**，而开机时谁后挂是随机的——两个都装就等于每次开机掷硬币。所以启用前会做四层判定，任一命中就拒绝并点名：

| 判定 | 依据 | 为什么需要 |
|---|---|---|
| 挂载来源不是我们 | `/proc/self/mounts` 里 `/system/etc/hosts` 的源 | 最权威：谁在挂载就是谁说了算 |
| bindhosts 已启用 | `/data/adb/modules/bindhosts` 或 `/data/adb/bindhosts` 存在，且未被 `disable`/`remove` | 它的 hosts 在 `/data/adb/modules/bindhosts/system/etc/hosts`；除普通 bind mount 外还能走 **overlayfs / kernel umount+injection / nomount 注入**，后几种在 `/proc/self/mounts` 里**看不到** `/system/etc/hosts`，所以只查挂载表会把设备误判为空闲 |
| 启用的模块自带 hosts | `/data/adb/modules/*/system/etc/hosts`（跳过带 `disable` 的） | 它下次开机会挂上来 |
| 文件里有去广告条目 | `0.0.0.0` / `127.0.0.1` 行数 | 没有模块目录也能看出已被接管 |

这条判定**优先于挂载检查**：即使当前是我们的文件挂在上面（这个开机我们赢了），只要 bindhosts 处于启用状态就算冲突——否则每次开机谁赢是随机的。拒绝时的提示会给出**具体的接管者**（`bindhosts` / `hosts 模块 <id>` / 路径 / `去广告条目（N 行）`），并说明该把 mtalk 条目加进谁的列表。

**修复而不是硬抢**：开机脚本现在自己也会检查——`/proc/self/mounts` 里目标已被别人挂着时**跳过挂载**，并把原因写进 `/data/adb/fcmfix/conflict.log`；立即生效的那次启用同样只在"目标空闲或本来就是我们的"才 `umount` 后重挂。这样即使你先开了本模块、后来又装了 bindhosts，也不会出现"每次开机谁赢随机"的拉锯。

| 检测结果 | 行为 |
|---|---|
| VPN / TUN 代理 / HTTP 代理 / fake-ip | ❌ 禁止启用，提示点名到具体客户端 |
| bindhosts 接管且 hosts 含 mtalk 条目 | ✅ 视为预期方案，本模块无需启用 |
| bindhosts 接管但 hosts 无 mtalk 条目 | ❌ 禁止启用，提示去 bindhosts 启用 FCM hosts 源 |
| 其它模块已接管 hosts（挂载 / 模块自带 / 去广告） | ❌ 禁止启用，提示点名到具体接管者 |
| DNS 被污染 | ⚠️ 建议启用 |
| 直连 5228 正常 | ℹ️ 允许但不建议 |
| 直连 5228 失败 | ⚠️ 建议启用 |

### 隐藏桌面图标与磁贴

设置 → 兼容性 → 隐藏桌面图标。桌面入口是一个 `activity-alias`，隐藏时只禁用这个别名，`MainActivity` 本身仍然是 enabled + exported。

隐藏之后仍然有**三条**入口，都不需要恢复图标：

| 入口 | 说明 |
|---|---|
| LSPosed 管理器里的「打开」 | `MainActivity` 常驻一个 `MAIN` + `CATEGORY_INFO` intent-filter。LSPosed 用 `PackageManager.getLaunchIntentForPackage` 取启动意图，而这个 API **先查 `CATEGORY_INFO`、再退回 `CATEGORY_LAUNCHER`**，所以别名被禁用也拿得到意图。桌面不显示图标是因为启动器只查 `CATEGORY_LAUNCHER`——这也是这个入口能"存在但不可见"的原因 |
| 快捷设置磁贴 | 面板里的 FCMFix 磁贴，点击直接打开应用 |
| adb | `adb shell am start -n com.uuapi.fcmfix/.MainActivity` |

> 早期版本只禁用别名、没有 `CATEGORY_INFO` 入口，结果是隐藏图标后 LSPosed 里点不开、甚至不显示这个模块。CI 现在会断言两个入口同时存在（`Verify the app stays openable with the icon hidden`），改清单时掉了任何一个都会构建失败。

磁贴图标是专门的 24dp 单色矢量（面板会自动着色），文案随状态变化：**未接通 / 正常 / 需处理 / 异常**，点击直接打开应用。

### 自适应 Wi-Fi 心跳（默认关闭）

有的 Wi-Fi（NAT 老化、透明代理）会把 GMS 的长连接**静默**掐掉——不返回 RST，只是没响应。system_server 把 `GCM_HB_ALARM` 批处理到最长约 313 秒才重发心跳，这段时间里状态页会显示"连接还在但发出的数据没有得到回应"，推送就晚了或丢了。开了这个开关后，模块会：

1. 只在**当前是 Wi-Fi** 时会话级观察 GMS 的三个传输信号（`GCM_HB_ALARM` / `GCM_READ` / `GCM_CONN_ALARM`，来自 `PowerManagerService#acquireWakeLockInternal`）；
2. 连续两次确认"探针发出后连接死掉、且此前空闲 ≥55 秒"才认定是静默老化，按实测死链时长选档（≥5 分钟先从 mild 起，否则直接 standard）；
3. 确认后把**周期**心跳闹钟的投递窗口收紧到 180/85/50 秒（`AlarmManagerService#setImplLocked`），`GCM_HB_ALARM` 的 60 秒 ACK 超时闹钟不动触发时刻、只把被拉长的窗口压回 10 秒；
4. 换 Wi-Fi、关开关都会清零重学；不读 SSID/BSSID，不落盘。

移植自 [zopulus/fcmfix-coloros17](https://github.com/zopulus/fcmfix-coloros17) 的 `WifiHeartbeatPolicy` / `WifiHeartbeatFix`（策略类与其单测是原样搬运，两个 hook 点改写成我们的适配层并纳入状态页的分组上报：`wifi heartbeat wakelock` / `wifi heartbeat alarm clamp`，命中计数里另有 `wifi heartbeat tier` 与 `wifi heartbeat clamp`）。

> 为什么默认关闭：它改的是系统闹钟的投递时机，只对"连接被静默老化"的网络有收益；在没有这种问题的网络上开了没有坏处但也没有意义。
>
> 开启后状态页会多一行「Wi-Fi 心跳（自适应）」：显示当前档位（未收紧 / mild / standard / strict）与最近一次钳制的时间，不用翻 logcat 就能判断它是否在工作；配合「系统框架 Hook」里两组的命中数一起看。

### 固定待机分组（需 Root）

状态页早就会报「待机分组：受限 / 从不」，但从来只能提醒。被降级的应用，job 与闹钟会被推迟到几小时后 —— 推送到了，同步不来。设置 → 兼容性 → **固定待机分组** 会：

1. 用 `am get-standby-bucket` 读 GMS 与**所有手动放行**应用的当前分组；
2. 只对 40（极少使用）/ 45（受限）/ 50（从不）的调用 `am set-standby-bucket <pkg> active`；
3. 返回前先说清"谁原本是哪个分组"，失败时把 su 的输出原样给出。

为什么不需要还原日志：**待机分组不是用户设置**，系统会按使用情况自己重算，固定只是一次建议，会随时间自然失效。读不到分组（-1）的应用一律不动 —— 不在猜测上执行。

### GMS 被「强制停止」或「停用」时自动解除

两种状态都会让推送**一条都收不到**，而且都发生在任何闸门之前：

| 状态 | 判定 | 修复 |
|---|---|---|
| `force-stop`（已停止） | `ApplicationInfo.FLAG_STOPPED` | `PackageManagerInternal#setPackageStoppedState(pkg, false, user)`（取不到退回 `IPackageManager`） |
| `pm disable`（已停用） | `ApplicationInfo.enabled == false` | `setApplicationEnabledSetting(pkg, COMPONENT_ENABLED_STATE_DEFAULT, 0)` |

状态页会顶格显示 FAIL 行；开机配置加载完成与每次自查时自动解除。开关在 设置 → 兼容性，默认开启。

<details><summary>旧标题段落（保持原文）</summary>

### GMS 被"强制停止"时自动解除

被 `force-stop` 的应用收不到任何广播、不跑任何 job —— 这与"闸门拦截"完全不同，它在闸门之前就已经失败了，所以推送全丢、而其它诊断项全部失真（"没有连接""没命中"都只是结果）。模块会：

- 在**每次自查**（打开状态页/刷新）和**开机配置加载完成**时检查 `ApplicationInfo.FLAG_STOPPED`；
- 命中就调用 `PackageManagerInternal#setPackageStoppedState(pkg, false, user)`（`am force-stop` 的逆操作，取不到时退回 `IPackageManager` 同名接口）并记一条日志；
- 状态页在这种情况下会在 GMS 检查项之前顶格显示 FAIL：「GMS 处于「已停止」状态」，并说明点一次修复即可。

开关：设置 → 兼容性 → **自动解除 GMS 的「已停止」状态**，**默认开启**——它不是用户偏好，而是对别人造成的损坏的撤销（若你确实要长期冻结 GMS，把它关掉）。因为这是"默认开"的键，`ConfigSnapshot.optionOr` 用**键是否存在**来决定默认值：旧配置里没有这个键时必须按开启处理，不能按 false。

</details>

### 配置备份

设置 → 备份 → 导出配置 / 导入配置。纯文本格式，含放行列表、排除列表、全部开关与 hosts 数据源：

```
FCMFix config v1
autoAllow=true
autoEnableNotify=false
keepNotifications=false
adaptiveWifiHeartbeat=false
autoUnstopGms=true
noResponseNotification=false
hostsUrl=https://fcm-hosts.cagedbird.cn/fcm_dual.hosts
allow=com.example.app
```

换签名、换包名都会强制重装，而配置存在 LSPosed 的远程偏好里、卸载即丢——这个功能就是为此准备。导入时非包名条目会被丢弃（`../evil`、`$(reboot)` 之类无效），导入的选择器直接打开「下载」目录。

### 软重启系统框架

设置 → 兼容性 → 重启系统框架。更新模块后**不需要整机重启**：杀掉 `system_server` 让它重新加载新版本（约 30 秒，`/proc/uptime` 不会归零），Hook 与配置随之重新加载。

---

## 兼容性与降级设计

- **签名探测全部 fail-loud**：闸门方法按"方法名 + boolean 返回类型 + 参数形状"枚举匹配；类缺失 → `NoClassDefFoundError`、签名不匹配 → `NoSuchMethodError`，统一记 `hook error <组名>` 并**保持系统原行为**——任何单组失配不影响其他组；
- **运行期同样兜底**：hook 回调在分发层包 try/catch，单个回调抛异常时只限流记录并按未干预处理，不会把异常打进 system_server；
- **签名表显式声明**：`OplusAttribution` 只收录国行 PLK110（ColorOS 16/17）核对过的 3 张签名，未知 OTA 直接拒绝旁路而不是猜测参数位；
- **签名表有单测**：`OplusAttributionTest` / `HansSignatureTest` 固定住调用方 UID 下标与两种 `fastFreezeEnter` 形状，手改错一位会在 CI 失败；
- **诊断先于失效**：状态页把每组的实际安装结果摆在明面上，国际版与国行的类名差异可直接从失配详情定位。

**实测**：一加 15 PLK110（OxygenOS 16 / Android 16）、OnePlus 平板 OPD2415（OxygenOS 16.0.10.600 / Android 16，SDK 36）——推送修复、诊断、时间线全链路。

---

## 工程与质量

| 项 | 现状 |
|---|---|
| 单元测试 | **191 个**（纯 JVM，无 Robolectric）：信任模型、闸门签名表、hosts 解析与归属、连通性判定、延迟配对、未响应判定、配置备份、报告打码 |
| 静态检查 | CI 跑 `lintDebug`，当前 **0 error**（29 个 warning：反射访问、OldTargetApi、DefaultLocale、UseKtx 等，均非阻断） |
| 体积 | R8 + `shrinkResources` 后约 **5.5 MB**（ApkUiKit 0.12.0 更完整组件/图标/字体依赖）；keep 规则只保留 `XposedMain`、`xposed.**` 与 libxposed |
| 产物断言 | CI 在签名前验证 release 包仍含 `META-INF/xposed/java_init.list` 与 `com/uuapi/fcmfix/XposedMain`——R8 掉入口时包能装但一个 hook 都不会装，这个断言把它挡在发布之前 |
| 版本号 | 自 **1.0.0** 起 `versionName` 读根目录 `VERSION`（语义化版本，发版手动递增）；`versionCode` 仍由 tag 驱动（`git tag --list '[0-9]*-*'` 取最大 + 1）。两者通过 `-PfcmfixVersionCode` / `-PfcmfixVersionName` 传给 Gradle，`build.gradle` 不留硬编码版本号（本地构建回退 `1` / `dev-local`）；release tag 为 `<versionCode>-<versionName>` |
| 签名 | CI 用 [`uuapi/apkautosign@v1`](https://github.com/uuapi/apkautosign)，密钥只存在于 runner 临时目录；`SIGNING_CERT_SHA256` 指纹不符直接失败 |
| 发布说明 | `generate_release_notes: true`，按 commit 自动生成 |

---

## 构建

| 依赖 | 版本 |
|---|---|
| JDK | 17+（CI 与本仓库验证使用 21） |
| Android SDK | platform **37.2**（`platforms;android-37.2`）· build-tools **37.0.0** |
| Gradle | 9.7.1（wrapper 自带） |
| AGP / Kotlin | 9.1.0 / 2.4.20（AGP 9 内置 Kotlin，+ Compose compiler 插件） |
| ApkUiKit | `com.github.uuapi:apkuikit` 0.12.0（JitPack，四套皮肤 / 配色 / 控件 / 弹层 / 底栏 / 选色器 / 模板） |
| Compose / COUI | Compose BOM 2026.09.00 · Material3 1.5.0 · `io.github.itoseo:coui-material3` / `coui-icons` 17.0.1（由 ApkUiKit 传递） |
| 配色 / 玻璃 | `com.materialkolor:material-kolor` 5.0.1 · `io.github.fletchmckee.liquid:liquid-android` 1.1.1 |
| libxposed | `api` 102.0.0（compileOnly）· `interface`/`service` 101.0.0 |

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 同签名 release 包
./gradlew testDebugUnitTest lintDebug   # 本地跑一遍 CI 的检查
```

**签名**：CI 与本地构建共用同一把密钥（`~/.android-keys/personal.keystore`）。本地构建时在项目根放一个 `keystore.properties`（已 gitignore）：

```properties
storeFile=C:/Users/<你的用户名>/.android-keys/personal.keystore
storePassword=…
keyAlias=personal
keyPassword=…
```

存在时 debug/release 均以该密钥签名；不存在时回退默认 debug 签名。

CI 通过 `uuapi/apkautosign@v1` 签名，密钥来自仓库 Secrets：

| Secret / 变量 | 内容 |
|---|---|
| `AUTOSIGN_KEYSTORE_BASE64` | keystore 的 Base64 |
| `AUTOSIGN_KEYSTORE_PASSWORD` | 密钥库密码 |
| `AUTOSIGN_KEY_ALIAS` | `personal` |
| `AUTOSIGN_KEY_PASSWORD` | 密钥密码 |
| `SIGNING_CERT_SHA256`（变量） | 产物指纹强制校验，不符即失败 |

证书：`CN=uuapi Personal Android Signing, O=uuapi`（RSA 2048，100 年）
SHA-256：`BC:92:25:AC:F2:31:79:C2:E5:A5:CA:96:79:83:CD:6D:59:57:A9:85:26:CC:C3:CD:19:56:46:81:EC:FD:B6:1C`

> ⚠️ **2026-12-05 更换了签名密钥**，历史 release 与 tag 已删除，versionCode 从 1 重新开始。
> 已安装旧版本的用户必须**卸载重装**——先用「备份 → 导出配置」保存放行列表，重装后导入即可恢复。

---

## 发布到 LSPosed 仓库

LSPosed 管理器的「仓库」页读的是 `modules.lsposed.org`，而它背后是**一个模块一个 GitHub 仓库**：`Xposed-Modules-Repo/<applicationId>`。本模块的 applicationId 是 `io.github.uuapi.fcmfix`，对应仓库为 <https://github.com/Xposed-Modules-Repo/io.github.uuapi.fcmfix>。

**版本规则（自 1.0.0 起）**：

- 面向用户的版本号写在仓库根目录 [`VERSION`](VERSION)，采用语义化版本（如 `1.0.0`），发版时手动递增；CI 构建时会把它注入 APK 的 `versionName`。
- `versionCode` 继续由既有 release tag 递增（取最大 `<code>-*` 的 code + 1）；release tag 保持 LSPosed 要求的 `<versionCode>-<versionName>`（1.0.0 对应 `39-1.0.0`），资产为同一份已签名 APK。
- 1.0.0 之前的版本使用「日期_短 commit」作为 `versionName`，无需追溯改名。

**发布流程**（CI 已接好，不需要手工传包）：

| 步骤 | 内容 |
|---|---|
| Secret | `XPOSED_REPO_TOKEN`：维护 `Xposed-Modules-Repo/io.github.uuapi.fcmfix` 且有 `contents: write` 的 PAT；未配置时只跳过镜像，不影响本仓库 release |
| 触发 | 正常 `push` 到 `master`（改动落在 `app/src/**`、`app/build.gradle`、`gradle.properties` 或 `VERSION`），签名成功即自动发布 release |
| 镜像 | release 发布后触发 `.github/workflows/mirror-xposed.yml`，由 `mirror/mirror.py` 把同一份 APK 同步到 `Xposed-Modules-Repo/io.github.uuapi.fcmfix`；另有每 30 分钟兜底扫描和手动 dispatch |
| 上架条件 | 目标仓库的 **description 非空**（模块显示名）、有 `SUMMARY` 与 `README.md`、至少有一个带 APK 的合规 tag release |

> 首次提交工单见 `Xposed-Modules-Repo/submission` 的 `[submission] io.github.uuapi.fcmfix`。仓库 description 需在网页上设置（机器人建仓后维护者为 maintain 角色，API 无足够权限修改仓库元数据）；`SUMMARY` / `README.md` 由镜像脚本从 `mirror/descriptions/io.github.uuapi.fcmfix.txt` 同步。
>
> 不要往 `Xposed-Modules-Repo/com.kooritea.fcmfix` 发：那是上游的签名密钥，本分支换过密钥、versionCode 体系独立，发过去等于给上游用户一个装不上的「新版本」。

---

## 应用身份与迁移

当前 applicationId 是 **`io.github.uuapi.fcmfix`**（旧版为 `com.uuapi.fcmfix`）。改名的原因只有一条：
LSPosed 模块仓库要求**仓库名等于包名**，而 `com.*` 形式的包名必须是自有域名——没有域名时官方允许
`io.github.<用户名>` 前缀。代码包名（`com.uuapi.fcmfix.*`）没有变，只有应用身份变了。

**从旧版过来的人请按 [docs/migration.md](docs/migration.md) 的六步走**（导出配置 → 取消旧作用域 →
卸载旧版 → 安装新版 → 导入配置 → 重启）。新版会在状态页顶部自动警告"旧版仍安装"，因为两个模块同时加载
会把同一批 hook 各装一遍、且两套配置互不相通。

## 模块仓库镜像

镜像走中心流水线（`.github/workflows/mirror-xposed.yml` + `mirror/modules.txt`）：一个 `XPOSED_REPO_TOKEN` 配在本仓库一次，发布后触发并把缺失的 release 补到 `Xposed-Modules-Repo/<applicationId>`；`mirror/modules.txt` 当前为 `uuapi/fcmfix io.github.uuapi.fcmfix`。历史方案与包名规则见 [docs/lsposed-repo.md](docs/lsposed-repo.md)。

## 卸载与还原

卸载后不留下本模块造成的永久改动：

| 改动 | 卸载时怎么处理 |
|---|---|
| **被放行应用的通知开关**（「一键开启通知」改的是系统设置，不是你亲手开的） | 写入日志（`config` 组的 `notifyJournal`，条目是 `包名\|uid`）。开启时按**每个已安装用户**各来一次，分身因此也能收到通知；卸载瞬间由 system_server 收到 `PACKAGE_REMOVED` 后逐个 UID 关回，并记 `卸载还原：关闭 <包名> 的通知（uid=…）`。已经是开启状态的不会记日志，所以不存在"误关别人通知"；旧格式（无 uid）的条目按用户 0 处理 |
| **hosts 挂载**（`/data/adb/fcmfix/hosts` → `/system/etc/hosts`） | 先尝试当场 `umount`；只有 `/proc/self/mounts` 里源是本模块那个文件时才动手，绝不误删 bindhost/去广告模块的挂载。拿不到权限就交给开机脚本：它检测到包已不存在后删除自身与 `/data/adb/fcmfix` |
| **桌面图标别名 / 快捷设置磁贴 / hook** | 无需还原：别名随应用一起消失；磁贴由 SystemUI 在包不存在后自行清理；hook 随模块卸载停止加载 |

> 「撤销」不必等到卸载：设置 → 兼容性 → **撤销本模块开启的通知** 走同一条通道、只关日志里记录过的那些，日志逐条写明 `uid=`。你自己在系统设置里开的通知不在日志里，不会被碰。
>
> ⚠️ 唯一的死角：如果卸载时模块**已在 LSPosed 里被停用**（hook 没有加载），system_server 里没有代码可执行，通知开关就还原不了。这种情况先在 LSPosed 里重新启用模块、打开一次应用让它加载，再卸载。

---

## 安装

1. LSPosed 中启用模块，作用域勾选 **系统框架**（可选 **电池**，用于拦截电池服务的 GMS 封网写入；不勾选时这 4 组 hook 不会加载，状态页也不会为它们显示行），重启手机；
2. 打开应用，在「应用」页放行需要推送的应用（或设置中「放行所有包含 FCM 的应用」），确认这些应用**通知已开启**（状态页 FAIL 会提示，横幅可一键开启）；
3. 压制后台的模块（如 NoActive）请确保 **GMS 在其白名单**、并开启其自身的 FCM 救援开关——两个 FCMFix 系模块不要同时启用。

> 本模块**不需要**把 `com.google.android.gms` 加进作用域：上游那个 GMS 侧的 reconnect 调试辅助没有安装（见 `XposedMain` 注释），推送链路全部由 system_server 侧的 hook 完成。

> ⚠️ system_server 级 Hook：安装前请保留进入安全模式或禁用模块的恢复手段；OTA 后 Hook 失配时会保持系统原行为并在状态页显示。

---

## 排障

先看**状态页**：连接、连通性、声音、渠道、hook 组失配都会直接给出结论与建议。命令行辅助：

```bash
# Hook 安装与投递日志
adb logcat -d | grep "\[fcmfix\]"

# stopped 广播是否还被丢弃
adb logcat | grep -iE "Failed to broadcast to stopped|Send Forced Start Broadcast"

# 冻结类压制模块是否在丢广播（NoActive 特征）
adb logcat | grep -iE "Skip broadcast to frozen|FCM推送"
```

| 现象 | 大概率原因 | 怎么确认 |
|---|---|---|
| 状态页「系统框架 Hook」不是 29 项 | 作用域没勾 / 框架 API 版本低 / 固件类名差异 | 看失配原因；`hook error` 同步在 logcat |
| 「系统框架没有响应」 | 刚软重启完，框架还没起来 | 应用会自动重试 3 次；仍失败则重开应用 |
| 「系统框架运行 vX，当前安装 vY」 | 更新模块后没重启 | 设置 → 兼容性 → **重启系统框架** |
| 收到推送但通知不弹 | 通知权限 / 渠道静音 / 应用自身逻辑 | 应用详情里的「通知」「被静音的渠道」两行 |
| 完全没有推送痕迹 | 443 不通拿不到 token，或 GMS 被冻结 | 状态页「Google 连通性」与 GMS 状态行 |
| 开着 TUN 代理时状态页显示「FCM 连接无法识别」 | cgroup eBPF 等透明代理改写了目标地址，系统框架看不到原始连接 | 这是 INFO 不是故障；以实际推送和 FCM Diagnostics 为准，报告里会附 GMS 的回环连接 |
| 「配置同步」不一致 | 框架侧配置缓存 | 重启系统框架；模块已把加载期间到达的更新排队重跑 |
| 导出报告失败 | 无 Root / 脚本异常 | 失败信息现在会区分这两种情况 |

已知限制：

- **多用户 / 应用分身**：推送链路的豁免按 UID 解析，SoC 分身（ColorOS MultiApp，用户 999）里的同名应用会拿到自己的 UID，不再只惠及主用户（移植自 ColorOS 版 `b1e894b`）。**状态页/报告会额外列出次要用户与分身中的 GMS / 已放行应用诊断**（「分身与多用户」行，包含通知开关、待机分组与停止状态）；只有存在非主用户或分身时才显示该行。
- **系统框架启动完成前不介入**：hook 依据 `sys.boot_completed` 放行（旧版本是固定 `sleep 60`，解锁后的第一分钟全部不生效）；属性 180 秒内没有变为 `1` 时按已完成处理，并在模块日志里写明。
- **电池侧 hook 需要勾选「电池」作用域**，否则那 4 组不会加载，状态页也不会出现「电池 Hook」这一行（勾了才上报，属于可选增强，不是故障）。
- **minSdk 31（Android 12）**：由 COUI-Kit 的 `minSdk = 31` 决定；早期（minSdk 29）在 Android 10 上「通知保留」失效的限制随之消失（`cancelAllNotificationsInt` 的 API 30+ 参数位现在始终可用）。
- **全部 hook 组纳入状态页**：`OplusProxyFix` 的 `OplusProxyBroadcast shouldProxy` 与 `OplusProxyWakeLock`（`unfreezeIfNeed`）已改为 `runHook` 上报，失配也会出现在状态页；`BroadcastFix` 的未响应监听器单独计为 `Broadcast result watcher`。Hans 的 `registerGmsRestrictObserver` / `updateGmsRestrict` / `isGoogleRestricInfoOn` 归 `OplusGoogleServiceFix` 独占（以前两边都挂过一份，后挂的那份在 Xposed 语义下永远不会执行，却照样报「生效」）。
- **Android 12/13 的生效时机**：这两个版本修改放行或开关后仍需重启手机或重启系统框架；设置页会显示对应提示。Android 14+ 由模块主动请求框架重新读取配置（状态页「配置同步」可确认）。
- **配置备份与同步**：备份文本已包含 `adaptiveWifiHeartbeat`、`autoUnstopGms` 与 `noResponseNotification`，旧备份未知键（包括已删除的 `noActiveCompat`）会被忽略；配置同步 flags 同样校验自适应 Wi-Fi 心跳开关。
- 部分框架（模拟器上实测 LSPosed v2.0.0）的 hook 侧远程配置有内存缓存，修改放行后系统框架可能读到旧值——状态页「配置同步」会显示不一致，重启手机后恢复。

---

## 与上游 / ColorOS 版对比

| | [上游 kooritea/fcmfix](https://github.com/kooritea/fcmfix) | [FCMFix ColorOS](https://github.com/ByteJuno/fcmfix-coloros) | **本分支** |
| --- | --- | --- | --- |
| 目标系统 | Android 10–15 通用 | 国行 ColorOS 16/17 | **OxygenOS 16 / ColorOS 16 系**（Android 16 实测） |
| 启动闸门 | 1 处（旧路径） | 7 组 | **7 组（移植）+ 旧路径保留** |
| GMS 侧修复 | ✗ | Google 联网 / Doze / 电池封网 | **同左（三组已移植，29 组 hook）** |
| 诊断 | logcat | 状态/应用/时间线三页 + 报告导出 | **同左 + 连通性 / 声音 / 延迟 / 渠道 / 断线归因 / 命中计数 / 版本一致性** |
| 一键开启通知 | ✗ | ✗ | **✓** |
| 自动放行 | ✗ | ✓ | **✓（含 excludeList）** |
| 配置备份 | ✗ | ✗ | **✓** |
| 软重启热更新 | ✗ | ✗ | **✓** |
| libxposed API | 101 | 100+ | **102**（min 101 保持兼容） |
| 界面 | 旧式列表 | Compose M3 | **Compose M3（同设计语言重实现，宽屏限宽）** |
| 签名 | 官方发布 | 官方发布 | **独立密钥（CN=uuapi Personal Android Signing）** |

---

## 参考引用

1. **kooritea/fcmfix**（上游，MIT）— `Failed to broadcast to stopped app` 的原始分析与修复；本仓库的 hook 框架、BroadcastFix、KeepNotification 均源于此。<https://github.com/kooritea/fcmfix>
2. **Artifical0/fcmfix-oneplus15-coloros16**（FCMFix ColorOS，MIT）— ColorOS 16/17 七组启动闸门的发现、`trustedDelivery` 信任模型、`OplusAttribution` 签名表、sock_diag 连接监测与 Compose UI 设计均来自该项目；本仓库在其 v13.2 基础上裁剪移植，2026-12 起同步到 v13.4 的变化（原仓库 `Artifical0/fcmfix-oneplus15-coloros16` 已改名为 `ByteJuno/fcmfix-coloros`）。**已移植** `b1e894b`（MultiApp 分身按广播目标用户解析 UID，免除窗口与 Hans 解冻不再只落在主用户）与 `bdb33d6`（cgroup eBPF 透明代理把连接改写到 127.128.0.0/9 时，不再误报"GMS 没有连接 FCM"，新增 `FCM 连接无法识别` 状态，报告脚本同时列出 GMS 的本机回环连接）。<https://github.com/ByteJuno/fcmfix-coloros> · 固件核对：<https://github.com/ByteJuno/fcmfix-coloros/blob/master/docs/firmware-notes.md> · 模块仓库：<https://github.com/Xposed-Modules-Repo/io.github.artifical0.fcmfix.coloros>
3. **NoActive**（`cn.myflv.noactive`）— 墓碑冻结模块；本仓库在开发中对其 Pro v400 反编译确认了 cgroup freezer + `freezeBinder` 机制与 `"Skip broadcast to frozen process"` 广播丢弃行为，以及 `receiveFCM` 的 15 秒解冻窗口。<https://github.com/Xposed-Modules-Repo/cn.myflv.noactive>
4. **libxposed 现代 API** — 模块基于 `io.github.libxposed:api`（本分支升至 102）。<https://github.com/libxposed/api> · <https://github.com/libxposed/service>
5. **LSPosed** — 运行容器与远程配置 / 作用域服务。<https://github.com/LSPosed/LSPosed>
6. **AOSP `FLAG_INCLUDE_STOPPED_PACKAGES`** — stopped 包广播语义。<https://developer.android.com/reference/android/content/Intent#FLAG_INCLUDE_STOPPED_PACKAGES>
7. **dontkillmyapp.com** — 厂商后台管控行为汇总（Oplus 部分）。<https://dontkillmyapp.com/oppo>

---

## 致谢与许可

- [kooritea](https://github.com/kooritea) 的上游 fcmfix 与 [ByteJuno（Artifical0）](https://github.com/Artifical0) 的 ColorOS 版是本分支的全部技术来源，深表感谢；
- 本分支遵循上游与 ColorOS 版的 **[MIT License](LICENSE)** 修改与分发；
- 分支维护：[uuapi/fcmfix](https://github.com/uuapi/fcmfix)。推送修复逻辑向上游对齐，闸门与诊断逻辑向 ColorOS 版对齐，差异均以注释标明出处。
