#!/bin/zsh
# 用沙盒和本文件夹的权限启动 AGY；不改 AGY 的全局设置。由 ./kiminai setup 生成
setopt extended_glob
cd "${0:A:h}" || exit 1
SERVER=@SERVER@
export KIMINAI_CONFIG=@CONFIG@
# 空闲 2 小时后整理长期记忆；已经有一个在等就不会重复启动
/usr/bin/python3 -B "$SERVER/memory.py" --watch >/dev/null 2>&1 </dev/null
export AGY_CLI_HIDE_LOGO=1 AGY_CLI_HIDE_ACCOUNT_INFO=1
# 一段对话一直用：到 20 万 token 自己压缩（空闲时更早，见 server.py），重新启动时接着上次那段
export AGY_CLI_AUTO_COMPACT_OVERRIDE=200K
if (( ! $# )); then L=$(/usr/bin/python3 -B "$SERVER/../kiminai" last-conv 2>/dev/null); [[ $L == [0-9a-f-]## && ${#L} == 36 ]] && set -- --conversation "$L"; fi
exec @AGY@ --sandbox --settings "$PWD/agy-settings.json" "$@"
