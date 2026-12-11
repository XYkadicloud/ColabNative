#!/usr/bin/env bash
# 一键构建 debug APK。
#   用法：./build-apk.sh [OAuth客户端ID]
# 不传 ID 也能构建，App 会以「本地模式」启动（新建/上传/编辑笔记本可用，登录与 Drive 不可用）。
set -euo pipefail
cd "$(dirname "$0")"

CLIENT_ID="${1:-}"
ARGS=(assembleDebug)
if [[ -n "$CLIENT_ID" ]]; then
  ARGS+=("-PcolabClientId=${CLIENT_ID}")
fi

./gradlew --no-daemon "${ARGS[@]}"
echo
echo "APK: app/build/outputs/apk/debug/app-debug.apk"
