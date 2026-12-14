# 从 `com.uuapi.fcmfix` 迁移到 `io.github.uuapi.fcmfix`

## 为什么改

LSPosed 模块仓库的硬性条件是 **仓库名必须等于 applicationId**，而反域名形式的 applicationId
必须是**你自己拥有的域名**（`com.uuapi.fcmfix` → 需要 `uuapi.com`）。没有域名时官方允许的方案是
`io.github.<用户名>` 前缀，所以应用身份改为 `io.github.uuapi.fcmfix`。

代码包名（`com.uuapi.fcmfix.*`）**没有改**，只改了应用身份 —— 对仓库是零成本的，对用户才是迁移成本。

## 用户要做的六步（顺序不能换）

| # | 操作 | 为什么 |
|---|---|---|
| 1 | 打开**旧版** → 设置 → 备份 → **导出配置** | 两个包名的配置互不可见，这是唯一可靠的传递方式 |
| 2 | 在 LSPosed 里**取消旧版的作用域**（系统框架 / 电池） | 两个模块同时加载会把同一批 hook 各装一遍 |
| 3 | **卸载旧版** | 卸载时它会把自己开过的通知开关还原（日志里有 `卸载还原`）；hosts 的开机脚本会在下次开机自删 |
| 4 | 安装 `io.github.uuapi.fcmfix`，在 LSPosed 里**勾选作用域** | 新包对 LSPosed 是一个新模块 |
| 5 | 打开新版 → 设置 → 备份 → **导入配置**（选第 1 步的文件） | 放行列表与开关都回来了 |
| 6 | **重启手机** | 新模块要重新装载 hook |

## 会变的东西 / 不会变的东西

| 项 | 迁移后 |
|---|---|
| 放行列表、开关、hosts 数据源 | 靠导出/导入带走（第 1、5 步） |
| 快捷设置磁贴 | 旧磁贴失效（包名变了），需要重新添加一次 |
| 桌面图标 | 旧图标随旧版卸载消失；新版图标默认显示（旧版如果隐藏过，需要在新版里再设一次） |
| hosts 挂载 | 旧的 `/data/adb/fcmfix/hosts` 与开机脚本路径不变，新版接管；旧版若还开着，卸载后由开机脚本自清 |
| 通知开关（一键开启过） | 旧版卸载时会还原；新版重新开启后记入自己的日志 |
| 已放行应用的推送 | 不受影响：修复逻辑与包名无关 |

## 新版会自动提示

新版启动后会检查旧包是否还在，状态页顶部会出现：

> **旧版模块 com.uuapi.fcmfix** — 同一批 hook 会被两个模块各装一遍，且配置互不相通。
> 请先在旧版里导出配置、取消它的 LSPosed 作用域，然后卸载旧版；再回到这里导入配置并重启手机。

这是唯一"会静默出问题"的地方（两套 hook、两套配置，状态页只描述其中一半），所以做成了**优先于其它行的告警**。

## 版本号与仓库

- 两条线的 `versionCode` 各自递增，互不比较；`io.github.uuapi.fcmfix` 从当前版本继续。
- 仓库镜像目标由 CI 按 applicationId 推导（`Xposed-Modules-Repo/$application_id`），所以改名后会自动指向
  `Xposed-Modules-Repo/io.github.uuapi.fcmfix` —— 那个仓库（2026-12-13 建立）从此才是正确目标。
- 上架流程见 [lsposed-repo.md](lsposed-repo.md)。

## 如何给旧包发最后一条过渡版

`applicationId` 默认是 `io.github.uuapi.fcmfix`，但可以一次性覆盖：

```
Actions → Android CI → Run workflow → app_id = com.uuapi.fcmfix
```

这条流水线会用旧包名打包并发布，版本里已包含全部修复与迁移提示（构建时不会自己警告"旧版仍安装"，
因为那条检查已经排除"自己就是旧包"的情况）。发完之后旧包不再更新，用户按六步迁移。

## 给旧包最后一条 release 的说明（可直接用）

```
这是 com.uuapi.fcmfix 的最后一次发布。

为了让模块能进入 LSPosed 官方仓库，应用身份迁移到 io.github.uuapi.fcmfix（LSPosed 要求仓库名
等于包名，而没有自有域名时只允许 io.github.<用户名> 前缀）。

迁移步骤：旧版里导出配置 → 取消旧版作用域 → 卸载旧版 → 安装新版 → 导入配置 → 重启手机。
详见 https://github.com/uuapi/fcmfix/blob/master/docs/migration.md

本版本功能无变化，未迁移也可以继续用，但不会再收到更新。
```
