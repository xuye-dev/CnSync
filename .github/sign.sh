#!/usr/bin/env bash
# 仅在受保护的发布环境签名，签名材料随步骤结束删除。
set -euo pipefail
umask 077
keyfile=$(mktemp)
trap 'rm -f "$keyfile"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$keyfile"
unset ANDROID_KEYSTORE_BASE64
test -s "$keyfile"
mkdir -p dist
name="CnSync-$GITHUB_REF_NAME-arm64-v8a.apk"
apk="dist/$name"
apksigner sign --ks "$keyfile" --ks-key-alias "$ANDROID_KEY_ALIAS" \
  --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
  --out "$apk" "$1"
unset ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_PASSWORD ANDROID_KEY_ALIAS
fingerprint=04f16b8bb6b9c8c3610683f0fd2cb2174c6752dd240cddaebf22f41ac24a6a2d
cert=$(apksigner verify --print-certs "$apk")
grep -Fq "certificate SHA-256 digest: $fingerprint" <<< "$cert" || {
  echo '正式证书与历史版本不符' >&2
  exit 1
}
code=$(sed -nE 's/^ +versionCode = ([0-9]+)$/\1/p' app/build.gradle.kts)
badging=$(aapt dump badging "$apk")
grep -Fq "package: name='cn.mycac.cnsync' versionCode='$code' versionName='${GITHUB_REF_NAME#v}'" <<< "$badging"
unzip -Z1 "$apk" | grep -Fx 'lib/arm64-v8a/libmemscan.so' > /dev/null
(cd dist && sha256sum "$name" > SHA256SUMS.txt)
