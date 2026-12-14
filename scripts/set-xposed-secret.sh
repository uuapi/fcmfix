#!/usr/bin/env bash
# 配好 CI 用的 XPOSED_REPO_TOKEN。
#
# 用法（token 只在你的 shell 里出现，不会回显）：
#   GITHUB_PAT=ghp_xxx scripts/set-xposed-secret.sh
#
# 需要：
#   - classic PAT，勾 `repo`（写 uuapi/fcmfix 的 secret + 往 Xposed-Modules-Repo 推 release 都要它）
#   - 该账号必须是 Xposed-Modules-Repo/io.github.uuapi.fcmfix 的协作者（机器人邀请后接受）
#
# 脚本会先验证「你是那个组织仓库的协作者」，再写 secret；不满足时会直接告出来，而不是留个 401 给 CI。

set -euo pipefail

PAT="${GITHUB_PAT:-}"
# 也可以只用文件传：把 PAT 存到文件里比贴进聊天安全，脚本跑完会删掉它。
if [ -z "$PAT" ] && [ -n "${TOKEN_FILE:-}" ] && [ -f "$TOKEN_FILE" ]; then
  PAT=$(head -n1 "$TOKEN_FILE" | tr -d '\r\n ')
fi
REPO="${REPO:-uuapi/fcmfix}"
XP_REPO="${XP_REPO:-Xposed-Modules-Repo/io.github.uuapi.fcmfix}"
SECRET_NAME="${SECRET_NAME:-XPOSED_REPO_TOKEN}"

if [ -z "$PAT" ]; then
  cat >&2 <<'EOF'
缺 token：请设置环境变量 GITHUB_PAT 后重跑。

  GITHUB_PAT=ghp_xxx scripts/set-xposed-secret.sh

在 https://github.com/settings/tokens/new 生成 classic PAT，勾选 `repo` 即可
（有效期建议 90 天，到期前记得换，CI 会因此停下来）。
EOF
  exit 2
fi

api() { curl -sS -H "Authorization: Bearer $PAT" -H "Accept: application/vnd.github+json" "$@"; }

login=$(api https://api.github.com/user | python3 -c 'import sys,json;print(json.load(sys.stdin).get("login",""))' 2>/dev/null || true)
if [ -z "$login" ]; then
  echo "token 无效（/user 返回空）" >&2
  exit 3
fi
echo "账号：$login"

push=$(api "https://api.github.com/repos/$XP_REPO" \
  | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("permissions",{}).get("push"))' 2>/dev/null || echo "")
if [ "$push" != "True" ]; then
  cat >&2 <<EOF
⚠️  $XP_REPO 没有写权限（permissions.push=$push）。

先接受机器人的维护者邀请（GitHub 通知/邮件里），或到
https://modules.lsposed.org/submission 提交工单：
  标题：[submission] io.github.uuapi.fcmfix
接受之后再重跑本脚本。没有这一步，secret 配了也推不上去。
EOF
  exit 4
fi
echo "组织仓库写权限：OK"

# 优先用 gh（它自己会做 sealed-box 加密）；没有 gh 就用 python + pynacl。
if command -v gh >/dev/null 2>&1; then
  GH_TOKEN="$PAT" gh secret set "$SECRET_NAME" --repo "$REPO" --body "$PAT"
elif python3 -c 'import nacl' >/dev/null 2>&1; then
  key_json=$(api "https://api.github.com/repos/$REPO/actions/secrets/public-key")
  key_id=$(printf '%s' "$key_json" | python3 -c 'import sys,json;print(json.load(sys.stdin)["key_id"])')
  enc=$(PAT="$PAT" KEY_JSON="$key_json" python3 - <<'PY'
import base64, json, os
from nacl import encoding, public
key = public.PublicKey(json.loads(os.environ["KEY_JSON"])["key"].encode(), encoding.Base64Encoder())
sealed = public.SealedBox(key).encrypt(os.environ["PAT"].encode())
print(base64.b64encode(sealed).decode())
PY
)
  api -X PUT "https://api.github.com/repos/$REPO/actions/secrets/$SECRET_NAME" \
    -d "$(KEY_ID="$key_id" ENC="$enc" python3 -c 'import json,os;print(json.dumps({"encrypted_value":os.environ["ENC"],"key_id":os.environ["KEY_ID"]}))')" \
    > /dev/null
else
  cat >&2 <<'EOF'
需要 `gh` 或 python3 的 `nacl`（PyNaCl）来加密 secret。任选其一：
  pip install pynacl
或直接在网页上加：
  仓库 Settings → Secrets and variables → Actions → New repository secret
  名称 XPOSED_REPO_TOKEN，值填你的 PAT
EOF
  exit 5
fi

# 复核：读得到即配置成功（值不可读）
code=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $PAT" \
  "https://api.github.com/repos/$REPO/actions/secrets/$SECRET_NAME")
if [ "$code" = "200" ]; then
  echo "✅ $REPO 的 $SECRET_NAME 已配置。下一次 push 到 master 就会镜像发布到 $XP_REPO。"
  if [ -n "${TOKEN_FILE:-}" ] && [ -f "$TOKEN_FILE" ]; then
    rm -f "$TOKEN_FILE" && echo "已删除临时 token 文件：$TOKEN_FILE"
  fi
else
  echo "⚠️  写入后读取返回 HTTP $code，请到仓库 Settings → Secrets 里确认。" >&2
  exit 6
fi
