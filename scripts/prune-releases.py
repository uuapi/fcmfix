#!/usr/bin/env python3
"""整理发布记录：保留最新的 N 个 release，删掉更早的 release 及其 tag，并清掉没有 release 的孤立 tag。

为什么需要它：CI 每次 push 都会发一个 release，于是改名前的每个提交都留下一个旧包名
（com.uuapi.fcmfix）的构建。这些构建对新用户没有意义，但**最后一个仍是老用户的重装/回退来源**，
所以默认保留 2 个（旧包最后一个 + 新包第一个），由调用方决定要不要保留更多。

用法：
  TOKEN=ghp_xxx python3 scripts/prune-releases.py --keep 2            # 真删
  TOKEN=ghp_xxx python3 scripts/prune-releases.py --keep 2 --dry-run  # 只打印计划
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.github.com"


def request(method: str, url: str, token: str, attempts: int = 5):
    """传输层错误（代理 502、连接重置）重试；HTTP 错误照常返回给调用方判断。"""
    last_error = None
    for attempt in range(attempts):
        req = urllib.request.Request(url, headers={
            **({"Authorization": "Bearer " + token} if token else {}),
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "prune-releases",
        }, method=method)
        try:
            with urllib.request.urlopen(req, timeout=60) as response:
                raw = response.read()
                return response.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as error:
            if error.code in (500, 502, 503, 504) and attempt + 1 < attempts:
                time.sleep(2 * (attempt + 1))
                last_error = error
                continue
            raw = error.read()
            try:
                return error.code, json.loads(raw) if raw else None
            except json.JSONDecodeError:
                return error.code, None
        except (urllib.error.URLError, TimeoutError) as error:
            last_error = error
            time.sleep(2 * (attempt + 1))
    raise last_error if last_error else RuntimeError("request failed")


def all_releases(repo: str, token: str):
    releases, page = [], 1
    while page <= 10:
        status, batch = request("GET", f"{API}/repos/{repo}/releases?per_page=100&page={page}", token)
        if status != 200 or not isinstance(batch, list):
            print(f"读取 release 失败：HTTP {status}", file=sys.stderr)
            break
        releases.extend(batch)
        if len(batch) < 100:
            break
        page += 1
    return releases


def all_tags(repo: str, token: str):
    tags, page = [], 1
    while page <= 10:
        status, batch = request("GET", f"{API}/repos/{repo}/tags?per_page=100&page={page}", token)
        if status != 200 or not isinstance(batch, list):
            break
        tags.extend(batch)
        if len(batch) < 100:
            break
        page += 1
    return [t["name"] for t in tags]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", default=os.environ.get("REPO", "uuapi/fcmfix"))
    parser.add_argument("--keep", type=int, default=int(os.environ.get("KEEP", "2")),
                        help="保留最新的 N 个 release（默认 2：旧包最后一个 + 新包第一个）")
    parser.add_argument("--dry-run", action="store_true",
                        default=os.environ.get("DRY_RUN", "").lower() in {"1", "true", "yes"})
    args = parser.parse_args()

    token = os.environ.get("TOKEN", "").strip()
    # dry-run 只需要读公开数据，不带 token 也能列出计划。
    if not token and not args.dry_run:
        print("缺 TOKEN（需要能删除本仓库 release 的 PAT）", file=sys.stderr)
        return 2

    releases = all_releases(args.repo, token)
    if not releases:
        print("没有 release")
        return 0
    releases.sort(key=lambda r: r.get("created_at", ""), reverse=True)

    keep = releases[: args.keep]
    drop = releases[args.keep:]
    print(f"共 {len(releases)} 个 release；保留 {len(keep)} 个，删除 {len(drop)} 个")
    for r in keep:
        print(f"  保留 {r['tag_name']}")
    for r in drop:
        print(f"  删除 {r['tag_name']}（{r['created_at']}）")

    deleted_tags = set()
    failures = 0
    for r in drop:
        if args.dry_run:
            continue
        status, _ = request("DELETE", f"{API}/repos/{args.repo}/releases/{r['id']}", token)
        if status not in (204, 200):
            print(f"  删除 release {r['tag_name']} 失败：HTTP {status}")
            failures += 1
            continue
        tag = r["tag_name"]
        # 删 release 不会删 tag，必须单独删，否则 tag 列表还是一堆旧构建。
        status, _ = request(
            "DELETE", f"{API}/repos/{args.repo}/git/refs/tags/{urllib.parse.quote(tag, safe='')}", token)
        if status in (204, 200):
            deleted_tags.add(tag)
        elif status != 422:  # 422 = tag 已经不存在，无所谓
            print(f"  删除 tag {tag} 失败：HTTP {status}")
            failures += 1

    # 孤立 tag：没有对应 release 的那些（历史遗留，或上面删 release 失败时留下的）
    kept = {r["tag_name"] for r in keep}
    # dry-run 时 deleted_tags 是空的：要把"已排队删除"的也算进去，否则它们全被误报成孤立 tag。
    planned = {r["tag_name"] for r in drop}
    orphans = [t for t in all_tags(args.repo, token)
               if t not in kept and t not in deleted_tags and t not in planned]
    if orphans:
        print(f"孤立 tag {len(orphans)} 个：{', '.join(orphans[:8])}{' …' if len(orphans) > 8 else ''}")
        for tag in orphans:
            if args.dry_run:
                continue
            status, _ = request(
                "DELETE", f"{API}/repos/{args.repo}/git/refs/tags/{urllib.parse.quote(tag, safe='')}", token)
            if status not in (204, 200, 422):
                print(f"  删除孤立 tag {tag} 失败：HTTP {status}")
                failures += 1

    print(f"\n完成{'（dry-run，未改动）' if args.dry_run else ''}：删除 release {len(drop)} 个、"
          f"tag {len(deleted_tags)} 个、孤立 tag {len(orphans) if not args.dry_run else 0} 个，失败 {failures} 次")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
