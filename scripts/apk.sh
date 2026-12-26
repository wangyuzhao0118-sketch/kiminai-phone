#!/bin/bash
# 跑单元测试，打出签名安装包，放到 server/ 里供手机下载。第一次会联网下载 Gradle 和依赖。
# 第一次会在 ~/.config/kiminai-phone 生成签名密钥。请备份那个文件夹：以后更新 App 必须用同一把密钥。
set -euo pipefail
cd "$(dirname "$0")/../android"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}" ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
K="$HOME/.config/kiminai-phone"
if [ ! -f "$K/signing.properties" ]; then
  [ -e "$K/kiminai.keystore" ] && { echo "有密钥但缺 signing.properties，请从备份恢复" >&2; exit 1; }
  ( umask 077; mkdir -p "$K"; KP="$(openssl rand -hex 24)"; export KP
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$K/kiminai.keystore" -alias kiminai -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Kiminai" -storepass:env KP -keypass:env KP 2>/dev/null
    printf 'file=%s\npassword=%s\n' "$K/kiminai.keystore" "$KP" > "$K/signing.properties" )
fi
./gradlew :app:testDebugUnitTest :app:assembleRelease -q --console=plain "$@"
cp app/build/outputs/apk/release/app-release.apk ../server/kiminai.apk
# 版本说明：App 靠它知道有没有新版，“改了什么”取自 CHANGELOG 里写着这个版本号的那几行
/usr/bin/python3 - <<'P'
import hashlib, json, re
g = open("app/build.gradle.kts", encoding="utf-8").read(); v = re.search(r'versionName = "([^"]+)"', g)[1]; b = open("../server/kiminai.apk", "rb").read()
notes = [re.sub(r"\s*App %s。$" % re.escape(v), "", l[2:].strip()) for l in open("../CHANGELOG.md", encoding="utf-8") if l.startswith("- ") and l.rstrip().endswith("App %s。" % v)]
json.dump({"code": int(re.search(r"versionCode = (\d+)", g)[1]), "name": v, "size": len(b), "sha256": hashlib.sha256(b).hexdigest(), "notes": notes}, open("../server/kiminai.json", "w", encoding="utf-8"), ensure_ascii=False)
P
ls -lh ../server/kiminai.apk; echo "放好了。手机服务在别的电脑上的话，把 server/kiminai.apk 和 server/kiminai.json 一起复制过去。"
