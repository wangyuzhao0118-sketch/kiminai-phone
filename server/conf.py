"""读 config.json（由 ./kiminai setup 生成），没写的用默认值。环境变量 KIMINAI_CONFIG 可以指定别的配置文件，测试时用。"""
import json, os, shutil
HOME = os.path.expanduser("~"); HERE = os.path.dirname(os.path.realpath(__file__)); REPO = os.path.dirname(HERE)
FILE = os.environ.get("KIMINAI_CONFIG") or REPO + "/config.json"
DEFAULT = {
    "user": "",                 # 怎么称呼你，可以不写
    "folder": "~/Kiminai",      # 助理的工作文件夹：她只能读写这里
    "data": "~/Library/Application Support/KiminaiPhone",  # 配对、提醒和日志，助理读不到
    "port": 8790,
    "bot": "kiminai",           # 助理所在的后台终端
    "service": "kiminai-server",  # 手机服务所在的后台终端
    "voice": "Tingting",        # macOS 自带的声音，写 "" 就不能念
    "releases": "https://github.com/wangyuzhao0118-sketch/kiminai-phone/releases/latest/download",  # ./kiminai app 从这里下载安装包
    "auto_memory": True,        # 空闲 2 小时后整理长期记忆，每天最多一次，会用一点额度
}
def load():
    try: d = json.load(open(FILE, encoding="utf-8"))
    except FileNotFoundError: d = {}
    except ValueError as e: raise SystemExit("config.json 写得不对：%s" % e)
    return {**DEFAULT, **d}
def real(p): return os.path.realpath(os.path.expanduser(p))
def program(name): return shutil.which(name) or next((p for p in (HOME + "/.local/bin/" + name, "/opt/homebrew/bin/" + name, "/usr/local/bin/" + name) if os.path.exists(p)), HOME + "/.local/bin/" + name)
C = load(); USER = " ".join(str(C["user"]).split())[:20]; ROOT, DATA = real(C["folder"]), real(C["data"]); PORT, BOT, SERVICE = int(C["port"]), C["bot"], C["service"]
VOICE, MEMORY = C["voice"], C["auto_memory"] is True; HC, AGY = program("hc"), program("agy"); AGY_HOME = HOME + "/.gemini/antigravity-cli"
