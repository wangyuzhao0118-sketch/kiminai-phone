#!/usr/bin/env python3
"""基米奈的提醒和定时任务。server.py 用它到点执行；“tasks.py mcp” 是给 AGY 用的工具。
- 提醒（remind）：到点只发一条通知，不用额度。
- 定时任务（do）：到点把内容发给基米奈去做；添加时要用户点允许（agy-settings.json 里是 ask）。
数据在手机服务的数据文件夹里，助理的沙盒写不到，只能通过这里的工具改。"""
import calendar, fcntl, json, os, re, secrets, sys, time, unicodedata
from datetime import date, datetime, timedelta
sys.path.insert(0, os.path.dirname(os.path.realpath(__file__)))
import conf
DATA = conf.DATA
FILE = DATA + "/tasks.json"; MAX, KEEP = 50, 20
TAG = "[定时任务]"; WEEK = "一二三四五六日"; REPEAT = ("once", "daily", "weekly", "monthly")

def load():
    try: d = json.load(open(FILE, encoding="utf-8"))
    except (OSError, ValueError): d = {}
    return {"items": d.get("items", []), "done": d.get("done", []), "runs": d.get("runs", {})}
def edit(fn):
    """读、改、写都在同一把锁里：手机服务和 AGY 的工具是两个程序"""
    os.makedirs(DATA, mode=0o700, exist_ok=True)
    with open(DATA + "/tasks.lock", "w") as lk:
        fcntl.flock(lk, fcntl.LOCK_EX); d = load(); r = fn(d); t = FILE + "." + secrets.token_hex(4)
        with os.fdopen(os.open(t, os.O_WRONLY | os.O_CREAT, 0o600), "w", encoding="utf-8") as f: json.dump(d, f, ensure_ascii=False, indent=1)
        os.replace(t, FILE); return r

def clean(s, n, lines=False):
    s = "".join(c for c in str(s or "") if (lines and c == "\n") or unicodedata.category(c)[0] != "C").strip()
    return (s if lines else " ".join(s.split()))[:n]
def make(kind, a):
    """检查参数，返回一条任务；有问题就用中文说清楚"""
    text = clean(a.get("text"), 2000 if kind == "do" else 300, kind == "do"); name = clean(a.get("name"), 30) or clean(re.split(r"[，。；！？\n]", text)[0], 24) or clean(text, 24)
    if not text: raise ValueError("没写内容")
    if TAG in text or TAG in name or text[:1] in "/!": raise ValueError("内容不能以 / 或 ! 开头，也不能带“%s”" % TAG)
    rep = str(a.get("repeat") or "once").strip()
    if rep not in REPEAT: raise ValueError("repeat 只能是 " + "、".join(REPEAT))
    m = re.fullmatch(r"(\d{1,2}):(\d{2})", str(a.get("time", "")).strip())
    if not m or int(m[1]) > 23 or int(m[2]) > 59: raise ValueError("time 要写成 24 小时制的 HH:MM")
    t = {"id": secrets.token_hex(4), "kind": kind, "name": name, "text": text, "repeat": rep, "time": "%02d:%s" % (int(m[1]), m[2]), "date": "", "days": [], "paused": False, "created": int(time.time()), "last": None}
    if rep == "once":
        try: t["date"] = date.fromisoformat(str(a.get("date", "")).strip()).isoformat()
        except ValueError: raise ValueError("只做一次的要写 date，格式 YYYY-MM-DD")
    elif rep != "daily":
        d = a.get("days"); d = d if isinstance(d, list) else re.findall(r"\d+", str(d or "")); d = sorted({int(x) for x in d}); top = 7 if rep == "weekly" else 31
        if not d or d[0] < 1 or d[-1] > top: raise ValueError("days 要写 1 到 %d，例如 1,5" % top)
        t["days"] = d
    t["next"] = after(t, time.time())
    if t["next"] is None: raise ValueError("这个时间已经过了")
    return t
def after(t, now):
    """now 之后最近一次的时间；没有就返回 None。没有 31 日的月份，在当月最后一天做"""
    h, m = map(int, t["time"].split(":")); at = lambda d: int(datetime(d.year, d.month, d.day, h, m).timestamp())
    if t["repeat"] == "once": x = at(date.fromisoformat(t["date"])); return x if x > now else None
    d = date.fromtimestamp(now)
    for i in range(70):
        e = d + timedelta(days=i); last = calendar.monthrange(e.year, e.month)[1]
        ok = t["repeat"] == "daily" or (t["repeat"] == "weekly" and e.isoweekday() in t["days"]) or (t["repeat"] == "monthly" and e.day in {min(x, last) for x in t["days"]})
        if ok and at(e) > now: return at(e)
    return None
def rule(t):
    if t["repeat"] == "once": d = date.fromisoformat(t["date"]); return "%d月%d日 %s" % (d.month, d.day, t["time"])
    if t["repeat"] == "daily": return "每天 " + t["time"]
    if t["repeat"] == "monthly": return "每月 %s 日 %s" % ("、".join(map(str, t["days"])), t["time"])
    return ("工作日 " if t["days"] == [1, 2, 3, 4, 5] else "每天 " if len(t["days"]) == 7 else "每周%s " % "、".join(WEEK[x - 1] for x in t["days"])) + t["time"]

def add(kind, a):
    t = make(kind, a)
    def f(d):
        if len(d["items"]) >= MAX: raise ValueError("已经有 %d 条了，先删几条" % MAX)
        if any(all(x[k] == t[k] for k in ("kind", "text", "repeat", "time", "date", "days")) for x in d["items"]): raise ValueError("已经有一条一样的了")
        d["items"].append(t); return t
    return edit(f)
def change(ident, op, now=None):
    now = now or time.time()
    def f(d):
        t = next((x for x in d["items"] if x["id"] == ident), None)
        if op == "restore":
            i = next((i for i, x in enumerate(d["done"]) if x["id"] == ident), None)
            if i is None: raise ValueError("找不到这一条")
            t = d["done"].pop(i); t.pop("gone", None); t["next"] = after(t, now)
            if t["next"] is None: d["done"].insert(i, t); raise ValueError("时间已经过了，不能恢复")
            d["items"].append(t); return t
        if t is None: raise ValueError("没有编号是 %s 的任务" % ident)
        if op == "delete": d["items"].remove(t); t["gone"] = "删除"; d["done"].insert(0, t); del d["done"][KEEP:]
        elif op == "pause": t["paused"] = True
        elif op == "resume":
            n = after(t, now)
            if n is None: raise ValueError("时间已经过了，重新加一条吧")
            t["paused"] = False; t["next"] = n
        elif op == "run": t["now"] = True
        else: raise ValueError("没有这个操作")
        return t
    return edit(f)
def take(ident, now):
    """到点了：先排好下一次再去做，这样中途出错也不会重复做"""
    def f(d):
        t = next((x for x in d["items"] if x["id"] == ident), None)
        if not t: return None
        r = dict(t); early = t.pop("now", False) and t["next"] > now
        if not early:
            t["next"] = after(t, now)
            if t["next"] is None: d["items"].remove(t); t["gone"] = "做过"; d["done"].insert(0, t); del d["done"][KEEP:]
        if t["kind"] == "do": k = date.fromtimestamp(now).isoformat(); d["runs"] = {k: d["runs"].get(k, 0) + 1}
        return r
    return edit(f)
def result(ident, text, ok, now):
    def f(d):
        for t in d["items"] + d["done"]:
            if t["id"] == ident: t["last"] = {"at": int(now), "text": clean(text, 600, True), "ok": ok}
    edit(f)
def view(t): return {**{k: t.get(k) for k in ("id", "kind", "name", "text", "paused", "last", "next", "gone", "repeat")}, "rule": rule(t)}

# ---------- 固定会自动做的事 ----------
BIG = int(os.environ.get("KIMINAI_BIG", 80000)); MEMORY = conf.ROOT + "/.agents/memory-state.json"
def auto(now=None):
    """整理记忆和压缩对话：这里只读它们的记录给人看"""
    now = now or time.time(); today = date.fromtimestamp(now)
    def js(p):
        try: d = json.load(open(p, encoding="utf-8")); return d if isinstance(d, dict) else {}
        except (OSError, ValueError): return {}
    def day(s):
        try: d = date.fromisoformat(str(s))
        except ValueError: return "还没有过"
        return {0: "今天", 1: "昨天"}.get((today - d).days, "%d月%d日" % (d.month, d.day))
    def row(name, rule, state, ok=True): return {"name": name, "rule": rule, "state": state, "ok": ok}
    m, c = js(MEMORY), js(DATA + "/context.json")
    bad = m.get("try_day") == today.isoformat() and m.get("tries", 0) >= 3 and day(m.get("done")) != "今天"
    a = row("整理长期记忆", "空闲 2 小时后，每天最多一次", "今天没成功，明天再试" if bad else "今天整理过了" if day(m.get("done")) == "今天" else "上次：" + day(m.get("done")), not bad)
    x = js(DATA + "/events.json").get("memo", {}).get("compact", {}).get("at"); k = min(100, round((c.get("tokens") or 0) * 100 / BIG))
    return ([a] if conf.MEMORY else []) + [row("压缩对话", "聊得够长，又有 20 分钟没说话时", ("够长了，等空闲" if k >= 100 else "还不用，长度到了 %d%%" % k) + ("；上次：" + day(date.fromtimestamp(x)) if x else ""))]

# ---------- 给 AGY 用的工具 ----------
S = {"type": "string"}; WHEN = {"repeat": {**S, "description": "once、daily、weekly 或 monthly"}, "time": {**S, "description": "24 小时制 HH:MM"}, "date": {**S, "description": "只做一次时写，YYYY-MM-DD"}, "days": {**S, "description": "weekly 写 1 到 7（1 是周一），monthly 写几号，用逗号隔开"}}
def tool(name, text, props, need): return {"name": name, "description": text, "inputSchema": {"type": "object", "properties": props, "required": need}}
TOOLS = [tool("remind", "到点在用户手机上发一条提醒，不用额度。text 写提醒的话。", {"text": S, **WHEN}, ["text", "repeat", "time"]),
         tool("schedule", "到点由你自己去做一件事，比如每周整理、每天看一次。text 把要做的事写完整，到时候只看得到这段话。用户会先看到内容再点允许。", {"name": {**S, "description": "几个字的名字"}, "text": S, **WHEN}, ["name", "text", "repeat", "time"]),
         tool("list", "列出所有提醒和定时任务", {}, []), tool("remove", "删除一条，手机上可以恢复", {"id": S}, ["id"]), tool("pause", "先停用一条", {"id": S}, ["id"]), tool("resume", "重新启用一条", {"id": S}, ["id"])]
def line(t): return "%s｜%s｜%s｜%s｜%s%s" % (t["id"], "提醒" if t["kind"] == "remind" else "定时任务", t["name"], rule(t), datetime.fromtimestamp(t["next"]).strftime("下次 %Y-%m-%d %H:%M"), "｜已停用" if t["paused"] else "")
def call(name, a):
    if name == "remind": return "加好了：" + line(add("remind", a))
    if name == "schedule": return "加好了：" + line(add("do", a))
    if name == "list": return "\n".join(line(t) for t in sorted(load()["items"], key=lambda t: t["next"])) or "还没有"
    if name in ("remove", "pause", "resume"): t = change(str(a.get("id", "")), "delete" if name == "remove" else name); return {"remove": "删掉了：", "pause": "停用了：", "resume": "启用了："}[name] + t["name"]
    raise ValueError("没有这个工具")
def mcp():
    for l in sys.stdin:
        try: q = json.loads(l)
        except ValueError: continue
        if not isinstance(q, dict) or "id" not in q: continue
        m, p, r = q.get("method"), q.get("params") or {}, {}
        if m == "initialize": r = {"protocolVersion": p.get("protocolVersion", "2025-06-18"), "capabilities": {"tools": {}}, "serverInfo": {"name": "tasks", "version": "1"}}
        elif m == "tools/list": r = {"tools": TOOLS}
        elif m == "tools/call":
            try: r = {"content": [{"type": "text", "text": call(p.get("name"), p.get("arguments") or {})}]}
            except ValueError as e: r = {"content": [{"type": "text", "text": "没成功：%s" % e}], "isError": True}
        elif m != "ping": print(json.dumps({"jsonrpc": "2.0", "id": q["id"], "error": {"code": -32601, "message": "没有这个方法"}}, ensure_ascii=False), flush=True); continue
        print(json.dumps({"jsonrpc": "2.0", "id": q["id"], "result": r}, ensure_ascii=False), flush=True)
if __name__ == "__main__":
    if sys.argv[1:] == ["mcp"]: mcp()
    else: print(call("list", {}))
