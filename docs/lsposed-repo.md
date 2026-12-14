# 把模块上架到 LSPosed 官方仓库

仓库规则以 <https://github.com/Xposed-Modules-Repo/.github/blob/main/profile/README.md> 与
<https://github.com/Xposed-Modules-Repo/submission/blob/main/README.md> 为准，本文是这两份原文的操作化版本。

## 硬性条件（原文）

模块仓库需要满足：

1. 仓库名**必须等于**模块的 applicationId（`Xposed-Modules-Repo/<applicationId>`）；
2. 仓库描述非空，内容为模块显示名；
3. 至少有一个 release；
4. release 里至少一个 `.apk` 资源，且 tag 必须是 `VersionCode-VersionName`。

提交方式：在 [`Xposed-Modules-Repo/submission`](https://github.com/Xposed-Modules-Repo/submission) 开一个标题为
`[submission] <applicationId>` 的 issue，机器人会建仓并邀请你当维护者。

## Application ID 规则（唯一的门槛）

- 用反域名（`com.xxx.yyy`）时**必须是自己拥有的域名**，并在根域名加 TXT 记录
  `lsposed-modules-repo-verification=<你的 GitHub 用户名>`。TXT 只是"快速通过"，域名本身是硬要求；
- **没有任何域名时，允许用 `io.github.<用户名>` 前缀**（组织需把成员关系设为公开）。

所以本模块（`com.uuapi.fcmfix`）只有三条路：

| 方案 | 代价 | 用户影响 |
|---|---|---|
| **A. 注册 `uuapi.com` + TXT 记录** | 域名年费 + DNS | **无**，包名不变 |
| **B. 包名改为 `io.github.uuapi.fcmfix`** | 一次改名（`applicationId` + 常量 + 仓库名） | 等于换应用：老用户重装，配置与 LSPosed 作用域需重配 |
| C. 申诉（`Appeal for package name/ownership`） | 时间 | 基本不会被批，可顺手一试 |

CI 里的镜像目标现在**从 `applicationId` 推导**（`Xposed-Modules-Repo/$app_id`），所以选 A 还是 B 都只改包名一处，工作流不用动。

## 提交工单（直接粘贴）

标题：

```
[submission] com.uuapi.fcmfix
```

（若走方案 B，把包名换成 `io.github.uuapi.fcmfix`。）

正文：

```
Module: FCMFix（OxygenOS / ColorOS 16/17 FCM 推送修复）
Application ID: com.uuapi.fcmfix
Source: https://github.com/uuapi/fcmfix
Issues: https://github.com/uuapi/fcmfix/issues
Releases: https://github.com/uuapi/fcmfix/releases
Signature: 自有密钥签名，指纹见 README「构建」一节

本模块是 MIT 许可的下游分支，继承 kooritea/fcmfix 与 ByteJuno/fcmfix-coloros 的思路，
但应用 ID、签名与版本历史均为本分支自有（不与上游共用包名，避免签名冲突）。
```

## 镜像架构：一个 token 管所有模块

`XPOSED_REPO_TOKEN` 只在**本仓库**配一次，供中心镜像流水线使用
（`.github/workflows/mirror-xposed.yml` + `mirror/modules.txt`）。模块自己的构建流水线不再碰 Xposed 仓库，
所以**新增模块不需要再配 secret**。

```
模块仓库 push → 打 tag 的 GitHub release（带 APK）
                     ↓  每 30 分钟（或手动触发）
mirror/mirror.py  ← 读 modules.txt，逐个比对 Xposed-Modules-Repo/<appId>
                     ↓  缺哪个补哪个
Xposed-Modules-Repo/<appId>/releases/tag/<versionCode>-<versionName>
```

为什么不是"每个模块 push 后立刻镜像"：跨仓库触发需要再一个 token（鸡生蛋）。30 分钟的延迟对使用体验没有影响，
要立刻同步时可以手动触发：

```
Actions → Mirror to Xposed repository → Run workflow
```

镜像脚本 `mirror/mirror.py` 只做幂等补差：已存在同 tag 就跳过；tag 不合规的会提示并跳过
（Xposed 的机器人收到推送后会自己纠正 tag）。某个模块出错不影响其它模块。

### 配一次 token

1. <https://github.com/settings/tokens/new> → classic，勾 `repo` → 生成；
2. 本仓库 → Settings → Secrets and variables → Actions → **New repository secret**；
3. 名称 `XPOSED_REPO_TOKEN`，值粘贴。

或者一条命令（token 不回显、不进日志，会先验证你在目标组织仓库里有写权限）：

```bash
GITHUB_PAT=ghp_xxx scripts/set-xposed-secret.sh
```

> 权限范围：classic `repo` 覆盖"写本仓库 secret"和"往 Xposed-Modules-Repo 推 release"两件事，最省事；
> 想最小化权限可以换 fine-grained PAT（本仓库 Secrets: write + 每个 Xposed 组织仓库 Contents: write），
> 代价是每加一个模块都要把它加进 token 的仓库白名单。
>
> **到期提醒**：PAT 建议 90 天。到期后镜像会静默停摆（Job Summary 会显示 401），日历上留个提醒。

### 新增一个模块（三步）

1. 到 <https://modules.lsposed.org/submission> 提 `[submission] <applicationId>`，接受维护者邀请；
2. 在 `mirror/modules.txt` 加一行：`<owner>/<repo>  <applicationId>`；
3. 该模块的 release tag 用 `<versionCode>-<versionName>`（本仓库的 CI 已经是这样），APK 作为资产。

之后中心流水线会自动补镜像，无需再配任何 secret。

## 通过之后（最容易漏的四件事）

1. **仓库描述**必须填模块名，空描述不会展示；
2. 机器人会建 `SUMMARY` 与 `README.md`，若为空模块**不会被展示**——这两个文件只能由维护者在网页上改
   （GitHub 限制：不能通过 API 更新仓库元数据）；
3. 每次发版都走 CI，tag 必须是 `VersionCode-VersionName`，APK 作为资产一起上传。
   **不要只替换已有 release 里的 APK**——机器人监听的是 release 事件，只换资产它不知道，tag 不会刷新；
4. 索引需要约 3 个工作日（提交/更新会触发 `Xposed-Modules-Repo/modules` 的构建）。

## 关于已经存在的 `io.github.uuapi.fcmfix`

这个仓库（2026-12-13 建立）与当前 applicationId `com.uuapi.fcmfix` **不一致**，按规则永远不会被收录：
`https://modules.lsposed.org/module/io.github.uuapi.fcmfix` 现在就是 404。两种处理：

- **选方案 B**：把包名改成 `io.github.uuapi.fcmfix`，这个仓库立刻变成正确的镜像目标；
- **选方案 A**：请机器人在原工单里删掉它，或不管（空壳，不影响 `com.uuapi.fcmfix` 的收录）。

## CI 诊断

`Check the Xposed module repository` 这一步会区分三种失败并写进 Job Summary：

| 情况 | Summary 里的提示 |
|---|---|
| 没配 `XPOSED_REPO_TOKEN` | 缺 PAT，并说明"用户仍可从 Releases 安装" |
| 目标仓库 404 | 给出提交工单的标题与链接 |
| token 无 `push` 权限 | 换成被邀请为维护者的账号重新生成 classic PAT |
