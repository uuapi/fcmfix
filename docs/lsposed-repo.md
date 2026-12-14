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

## 配置 `XPOSED_REPO_TOKEN`

这个 secret 只能是**你自己签发**的（PAT 的定义如此），CI 用的就是它。

前提：该账号必须是 `Xposed-Modules-Repo/<applicationId>` 的**协作者**——机器人建仓后会邀请你，
接受邀请前配了也推不上去。

### 方式一：网页（四步，最省事）

1. <https://github.com/settings/tokens/new> → 勾 `repo`，有效期建议 90 天 → 生成，复制；
2. 本仓库 → Settings → Secrets and variables → Actions → **New repository secret**；
3. 名称 `XPOSED_REPO_TOKEN`，值粘贴；
4. 随便 push 一次到 master，看 Job Summary 的「Xposed 仓库镜像」那一行。

### 方式二：一条命令（token 不回显、不进日志）

```bash
GITHUB_PAT=ghp_xxx scripts/set-xposed-secret.sh
```

脚本会先验证"你是那个组织仓库的协作者"，不满足就停下来说明原因，然后写 secret 并复核；
需要 `gh`，或 `pip install pynacl` 让它自己加密。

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
