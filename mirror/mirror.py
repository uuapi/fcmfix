#!/usr/bin/env python3
"""把各模块仓库的 release 镜像到 Xposed-Modules-Repo/<applicationId>。

为什么是"中心扫描"而不是"每个仓库各配一个 secret"：
  - Xposed 仓库要求仓库名 = applicationId，且 tag 必须是 "<versionCode>-<versionName>"；
  - 每个新模块都要在它自己的仓库里配一个 PAT，才能推 release——这是一次性劳动乘以模块数；
  - 把 token 收到一处、由一个定时任务去扫，新增模块就只剩"加一行配置 + 提一次仓库工单"。

用法：
  TOKEN=ghp_xxx python3 mirror/mirror.py            # 真跑
  TOKEN=ghp_xxx DRY_RUN=1 python3 mirror/mirror.py  # 只打印要做的事

配置：mirror/modules.txt，每行 "<owner>/<repo> <applicationId>"，可用 # 注释。
"""

from __future__ import annotations

import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.github.com"
TARGET_ORG = "Xposed-Modules-Repo"
TOKEN = os.environ.get("TOKEN", "").strip()
DRY_RUN = os.environ.get("DRY_RUN", "").lower() in {"1", "true", "yes"}
HERE = os.path.dirname(os.path.abspath(__file__))
CONFIG = os.path.join(HERE, "modules.txt")
DESCRIPTIONS = os.path.join(HERE, "descriptions")


def request(method: str, url: str, *, body: bytes | None = None, content_type: str = "application/json"):
    headers = {
        # Dry runs may go unauthenticated: enough for public repositories, and it makes the
        # scan testable without a token.
        **({"Authorization": "Bearer " + TOKEN} if TOKEN else {}),
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "xposed-mirror",
    }
    if body is not None:
        headers["Content-Type"] = content_type
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as response:
            raw = response.read()
            return response.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as error:
        raw = error.read()
        try:
            return error.code, json.loads(raw) if raw else None
        except json.JSONDecodeError:
            return error.code, {"message": raw.decode("utf-8", "replace")[:200]}


def load_modules() -> list[tuple[str, str]]:
    modules = []
    if not os.path.exists(CONFIG):
        return modules
    with open(CONFIG, encoding="utf-8") as handle:
        for raw in handle:
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split()
            if len(parts) != 2 or "/" not in parts[0]:
                print(f"跳过无法解析的行：{line}")
                continue
            modules.append((parts[0], parts[1]))
    return modules


def parse_tag(tag: str) -> tuple[int, str] | None:
    """"<versionCode>-<versionName>" -> (code, name); 不合规的 tag 由 Xposed 的机器人自己纠正。"""
    head, _, name = tag.partition("-")
    if not head.isdigit() or not name:
        return None
    return int(head), name


def latest_release(repo: str):
    status, releases = request("GET", f"{API}/repos/{repo}/releases?per_page=20")
    if status != 200 or not isinstance(releases, list):
        print(f"  读取 {repo} 的 release 失败：HTTP {status}")
        return None
    for release in releases:  # already newest first
        if release.get("draft"):
            continue
        apk = next((a for a in release.get("assets", []) if a["name"].endswith(".apk")), None)
        if apk is None:
            continue
        return release, apk
    print(f"  {repo} 没有带 APK 的 release，跳过")
    return None


def mirror(module_repo: str, app_id: str) -> bool:
    target = f"{TARGET_ORG}/{app_id}"
    print(f"[{module_repo}] -> {target}")

    status, _ = request("GET", f"{API}/repos/{target}")
    if status == 404:
        print(f"  {target} 不存在：先到 https://modules.lsposed.org/submission 提 "
              f"`[submission] {app_id}`，并接受维护者邀请")
        return False
    if status != 200:
        print(f"  读取 {target} 失败：HTTP {status}")
        return False

    found = latest_release(module_repo)
    if found is None:
        return False
    release, apk = found
    tag = release["tag_name"]
    if parse_tag(tag) is None:
        print(f"  release tag `{tag}` 不是 <versionCode>-<versionName>；"
              f"Xposed 的机器人会在推送后自动纠正，先跳过")
        return False

    status, _ = request("GET", f"{API}/repos/{target}/releases/tags/{tag}")
    if status == 200:
        print(f"  已镜像过 {tag}，跳过")
        return False
    if status not in (404, 200):
        print(f"  查询 {target} 的 tag {tag} 失败：HTTP {status}")
        return False

    if DRY_RUN:
        print(f"  [dry-run] 会创建 release {tag} 并上传 {apk['name']}（{apk['size']} 字节）")
        return False

    body = (release.get("body") or "") + \
        f"\n\n---\n源仓库：https://github.com/{module_repo}/releases/tag/{tag}"
    status, created = request("POST", f"{API}/repos/{target}/releases", body=json.dumps({
        "tag_name": tag,
        "name": release.get("name") or tag,
        "body": body.strip(),
        "draft": False,
    }).encode())
    if status not in (200, 201) or not created:
        print(f"  创建 release 失败：HTTP {status} {created}")
        return False

    upload_url = created["upload_url"].split("{", 1)[0]
    status, asset = request(
        "POST",
        f"{upload_url}?name={urllib.parse.quote(apk['name'])}",
        body=urllib.request.urlopen(apk["browser_download_url"], timeout=120).read(),
        content_type="application/vnd.android.package-archive",
    )
    if status not in (200, 201):
        print(f"  release 已建，但上传 APK 失败：HTTP {status} {asset}")
        return False
    print(f"  ✅ {tag} 已镜像（{apk['name']}）")
    return True


def put_file(repo: str, path: str, text: str, message: str) -> bool:
    """Create or update a file in the module repository; no-op when the content already matches."""
    import base64

    status, current = request("GET", f"{API}/repos/{repo}/contents/{path}")
    sha = None
    if status == 200 and isinstance(current, dict):
        try:
            existing = base64.b64decode(current.get("content", "")).decode("utf-8")
        except Exception:
            existing = None
        if existing == text:
            return False
        sha = current.get("sha")
    elif status != 404:
        print(f"  读取 {repo}/{path} 失败：HTTP {status}")
        return False

    payload = {
        "message": message,
        "content": base64.b64encode(text.encode()).decode(),
    }
    if sha:
        payload["sha"] = sha
    status, _ = request("PUT", f"{API}/repos/{repo}/contents/{path}", body=json.dumps(payload).encode())
    if status not in (200, 201):
        print(f"  写入 {repo}/{path} 失败：HTTP {status}")
        return False
    print(f"  {path} 已{'更新' if sha else '创建'}")
    return True


def sync_docs(app_id: str) -> None:
    """
    A module repository is only shown when it has a SUMMARY and a README, and the repository
    description is used as the module name. SUMMARY/README are files and can be written through the
    API; the description is repository metadata, which the maintainer has to set in the browser
    (Xposed's submission README says the API cannot update it).
    """
    source = os.path.join(DESCRIPTIONS, app_id + ".txt")
    if not os.path.exists(source):
        print(f"  没有 {app_id}.txt，跳过 SUMMARY/README 同步")
        return
    with open(source, encoding="utf-8") as handle:
        text = handle.read()
    summary, _, readme = text.partition("\n")

    target = f"{TARGET_ORG}/{app_id}"
    if DRY_RUN:
        print(f"  [dry-run] 会同步 SUMMARY（{len(summary.strip())} 字）与 README.md（{len(readme)} 字）")
    else:
        put_file(target, "SUMMARY", summary.strip() + "\n", f"docs: summary for {app_id}")
        put_file(target, "README.md", readme.strip() + "\n", f"docs: readme for {app_id}")
    print(f"  仓库描述需在网页设置：{summary.strip()}")


def main() -> int:
    if not TOKEN and not DRY_RUN:
        print("缺 TOKEN：请设置环境变量 TOKEN（需要能写 Xposed-Modules-Repo 的 PAT）", file=sys.stderr)
        return 2
    modules = load_modules()
    if not modules:
        print(f"{CONFIG} 里没有模块。格式：<owner>/<repo> <applicationId>")
        return 0

    mirrored = 0
    for module_repo, app_id in modules:
        try:
            if mirror(module_repo, app_id):
                mirrored += 1
            sync_docs(app_id)
        except Exception as error:  # 一个模块出错不能拖垮其它模块
            print(f"  {module_repo} 处理失败：{error}")
    print(f"\n本次镜像 {mirrored} 个模块" + ("（dry-run）" if DRY_RUN else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
