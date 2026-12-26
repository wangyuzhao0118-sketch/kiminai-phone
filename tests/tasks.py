"""提醒、定时任务和空闲压缩的规则测试，不用额度，也不用装 AGY。全用临时数据和假的助理：python3 tests/tasks.py"""
import json, os, shutil, subprocess, sys, tempfile, threading, time
from datetime import datetime
SRC = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + "/server"; T = os.path.realpath(tempfile.mkdtemp(prefix="kiminai-")); json.dump({"folder": T + "/work", "data": T}, open(T + "/config.json", "w")); os.makedirs(T + "/work/.agents"); os.environ.update(KIMINAI_CONFIG=T + "/config.json", KIMINAI_CALM="0"); sys.dont_write_bytecode = True; sys.argv = ["server.py", "--local"]; sys.path.insert(0, SRC)
import server as S, tasks as K
bad = 0
def ok(name, cond, extra=""):
    global bad; bad += not cond; print("通过" if cond else "失败", name, "" if cond else str(extra)[:300])
def no(name, f, word):
    try: f(); ok(name, False, "没有拒绝")
    except ValueError as e: ok(name, word in str(e), e)
at = lambda s: int(datetime.strptime(s, "%Y-%m-%d %H:%M").timestamp())
def nx(now, **k): t = {"repeat": "daily", "time": "08:00", "days": [], "date": "", **k}; n = K.after(t, at(now)); return n and datetime.fromtimestamp(n).strftime("%Y-%m-%d %H:%M")
ok("每天：今天还没到", nx("2026-12-25 07:00") == "2026-12-25 08:00"); ok("每天：已经过了", nx("2026-12-25 08:00") == "2026-12-26 08:00")
ok("每周五", nx("2026-12-25 09:00", repeat="weekly", days=[5]) == "2027-01-01 08:00"); ok("工作日跳过周末", nx("2026-12-25 09:00", repeat="weekly", days=[1, 2, 3, 4, 5]) == "2026-12-28 08:00")
ok("每月 31 日，二月在最后一天", nx("2027-02-01 09:00", repeat="monthly", days=[31]) == "2027-02-28 08:00"); ok("每月 15 日，下个月", nx("2026-12-25 09:00", repeat="monthly", days=[15]) == "2027-01-15 08:00")
ok("夏令时结束前后都是 8 点", nx("2027-04-03 09:00") == "2027-04-04 08:00" and nx("2027-10-02 09:00") == "2027-10-03 08:00"); ok("只一次，过了就没有", nx("2026-12-25 09:00", repeat="once", date="2026-12-25") is None)
no("没写内容", lambda: K.add("remind", {"text": " ", "time": "08:00", "repeat": "daily"}), "内容"); no("时间不对", lambda: K.add("remind", {"text": "a", "time": "25:00", "repeat": "daily"}), "HH:MM"); no("过去的时间", lambda: K.add("remind", {"text": "a", "time": "08:00", "date": "2020-01-01"}), "过了")
no("星期不对", lambda: K.add("remind", {"text": "a", "time": "08:00", "repeat": "weekly", "days": "8"}), "1 到 7"); no("不能是命令", lambda: K.add("do", {"text": "/clear", "time": "08:00", "repeat": "daily"}), "开头"); no("不能冒充定时任务", lambda: K.add("do", {"text": "x " + K.TAG, "time": "08:00", "repeat": "daily"}), "不能")
a = K.add("remind", {"text": "交作业", "time": "08:00", "repeat": "daily"}); no("重复的不加", lambda: K.add("remind", {"text": "交作业", "time": "08:00", "repeat": "daily"}), "一样")
ok("写成一句话", [K.rule({**a, "repeat": "weekly", "days": d}) for d in ([5], [1, 2, 3, 4, 5], [1, 3])] == ["每周五 08:00", "工作日 08:00", "每周一、三 08:00"])
K.change(a["id"], "delete"); ok("删除后能恢复", not K.load()["items"] and K.change(a["id"], "restore")["text"] == "交作业" and len(K.load()["items"]) == 1); K.change(a["id"], "pause"); ok("停用", K.load()["items"][0]["paused"]); K.change(a["id"], "resume")
[threading.Thread(target=lambda i=i: K.add("remind", {"text": "同时加 %d" % i, "time": "09:00", "repeat": "daily"})).start() for i in range(15)]; time.sleep(1); ok("同时写不丢", len(K.load()["items"]) == 16, len(K.load()["items"])); K.edit(lambda d: d["items"].clear())

# ---------- 到点执行 ----------
class Bot:
    def __init__(s): s.snap = {"status": "idle", "conv": "c1", "approval": None}; s.items = [{"id": 0, "role": "her", "text": "以前的话"}]; s.sent = []; s.woken = 0
    def need(s, *a):
        if s.snap["status"] != "idle": raise S.Oops("忙")
        return s.snap
    def type(s, t, *a): s.sent.append(t)
    def wake(s): s.woken += 1
B = S.BOT_ = Bot(); E = S.EVENTS = S.Events(); R = S.RUN = S.Runner(); now = time.time(); R.since = ("idle", now - 100)
def put(kind, ago, text="内容", **k): t = K.add(kind, {"name": "名字", "text": text, "time": "08:00", "repeat": "daily", **k}); K.edit(lambda d: next(x for x in d["items"] if x["id"] == t["id"]).update(next=int(now - ago))); return t
ev = lambda: [(e["kind"], e["title"], e["text"]) for e in E.items]
t = put("remind", 1, "喝水"); R.tick(now); R.tick(now + 3); ok("提醒只发一次，不找模型", ev() == [("remind", "提醒", "喝水")] and not B.sent, ev()); ok("提醒编号和手机闹钟一致", E.items[0]["key"].startswith("r:%s:" % t["id"])); ok("排好下一次", K.load()["items"][0]["next"] > now)
ok("手机闹钟：接下来 8 天", len(E.alarms()) in (7, 8) and E.alarms()[0]["text"] == "喝水"); t = put("remind", 90000, "太晚了"); n = E.n; R.tick(now); ok("晚了一天以上不再提醒", E.n == n); K.edit(lambda d: d["items"].clear())
d = put("do", 1, "看一下\n第二行"); R.tick(now); ok("到点发给她，带标记", B.sent == ["[定时任务] 名字\n看一下\n第二行"], B.sent); d2 = put("do", 1, "另一件"); R.tick(now + 1); ok("一次只做一件", len(B.sent) == 1)
B.snap = {**B.snap, "status": "working"}; R.tick(now + 2); B.snap = {**B.snap, "status": "blocked", "approval": {"id": "x1", "title": "要点“发送”吗？"}}; n = E.n; R.tick(now + 3); R.tick(now + 4); ok("要确认时通知一次", E.n == n + 1 and ev()[-1] == ("ask", "基米奈在等你确认", "要点“发送”吗？"), ev())
B.snap = {**B.snap, "status": "idle", "approval": None}; B.items.append({"id": 10, "role": "her", "text": "没有新内容"}); R.tick(now + 5); R.tick(now + 8); ok("做完通知结果", ("done", "名字：做完了", "没有新内容") in ev(), ev()); ok("记下结果", next(x for x in K.load()["items"] if x["id"] == d["id"])["last"]["text"] == "没有新内容"); ok("接着做下一件", len(B.sent) == 2, B.sent)
R.stop(); n = E.n; R.tick(now + 20); ok("叫停后不说做完了", E.n == n and next(x for x in K.load()["items"] if x["id"] == d2["id"])["last"]["text"] == "你叫停了"); K.edit(lambda d: d["items"].clear())
put("do", 1, "忙时"); B.snap["status"] = "working"; c = len(B.sent); R.tick(now + 30); ok("她忙时先等", len(B.sent) == c); B.snap["status"] = "off"; R.tick(now + 31); R.tick(now + 32); ok("没在运行就叫醒，10 分钟内只叫一次", B.woken == 1); K.edit(lambda d: d["items"].clear())
B.snap["status"] = "idle"; put("do", 4 * 3600, "太晚"); R.tick(now + 40); ok("晚 3 小时以上跳过并说明", len(B.sent) == c and ev()[-1][:2] == ("fail", "名字：没来得及做"), ev()[-1]); K.edit(lambda d: d["items"].clear())
iso = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(now + 3600)); S.save("context.json", {"conv": "c1", "tokens": 90000, "quota": {"gemini-5h": {"remaining_fraction": 0.03, "reset_time": iso}}}); q = put("do", 1, "没额度"); R.tick(now + 50); R.tick(now + 53); ok("额度快用完先不做，只说一次", len(B.sent) == c and [e for e in ev() if "先没做" in e[1]] == [("fail", "名字：先没做", "额度快用完了，恢复后再做")], ev()[-2:])
K.change(q["id"], "run"); R.tick(now + 60); ok("你点“马上做”就做", len(B.sent) == c + 1); R.stop(); K.edit(lambda d: (d["items"].clear(), d["runs"].update({time.strftime("%Y-%m-%d"): 12}))); S.save("context.json", {"conv": "c1", "tokens": 90000}); put("do", 1, "太多"); R.held = 0; R.tick(now + 70); ok("一天最多自动做 12 次", len(B.sent) == c + 1 and "12 次" in ev()[-1][2]); K.edit(lambda d: d["items"].clear())
# ---------- 空闲压缩 ----------
c = len(B.sent); R.since = ("idle", now - 600); R.tick(now + 80); ok("空闲不到 20 分钟不压缩", len(B.sent) == c); R.since = ("idle", now - 1300); R.tick(now); R.tick(now + 3); ok("够久又够长就压缩一次", B.sent[c:] == [S.COMPACT], B.sent[c:])
E.memo.clear(); B.type = lambda t: (_ for _ in ()).throw(S.Oops("没发出去")); R.tick(now); m = E.memo["compact"]["at"]; ok("没发出去就 10 分钟后再试", now - m == S.GAP - 600 or abs(now - m - S.GAP + 600) < 2, now - m); del B.type
c = len(B.sent); E.memo.clear(); S.save("context.json", {"conv": "c1", "tokens": 50000}); R.tick(now); S.save("context.json", {"conv": "别的", "tokens": 90000}); R.tick(now); ok("不够长、不是这段都不压缩", len(B.sent) == c)
# ---------- 记录和通知接口 ----------
u = lambda i, c: {"step_index": i, "type": "USER_INPUT", "content": "<USER_REQUEST>\n%s\n</USER_REQUEST>" % c}; p = lambda i, c: {"step_index": i, "type": "PLANNER_RESPONSE", "content": c}
r = S.items([u(0, "你好"), p(1, "在"), u(2, S.COMPACT), {"step_index": 3, "type": "CHECKPOINT", "content": "x"}, p(4, "好"), u(5, "[定时任务] 每周整理\n做这些"), p(6, "没有新内容"), u(7, "/compact 总结一下"), {"step_index": 8, "type": "CHECKPOINT"}, p(9, "总结")]); ok("自动压缩只显示一条分隔，任务显示名字", [(x["role"], x["text"][:6]) for x in r] == [("me", "你好"), ("her", "在"), ("note", "前面的聊天已"), ("task", "每周整理"), ("her", "没有新内容"), ("note", "前面的聊天已"), ("her", "总结")], r)
r = S.items([u(0, "天气"), {"step_index": 1, "type": "PLANNER_RESPONSE", "status": "DONE", "tool_calls": [{"name": "search_web", "args": {"query": "悉尼天气"}}]}, {"step_index": 2, "type": "GENERIC", "status": "DONE"}, {**p(3, "XP4d" * 9999), "status": "ERROR"}, p(4, "晴")]); ok("写坏作废的回答不显示，搜索写明搜什么", [x.get("text") or x["steps"] for x in r] == ["天气", ["搜索“悉尼天气”"], "晴"], str(r)[:300])
w = E.wait(-1, "", 0); ok("第一次连不补发旧通知", w["items"] == [] and w["last"] == E.n); t0 = time.time(); threading.Timer(0.5, lambda: E.add("info", "新的")).start(); w = E.wait(E.n, w["rev"], 5); ok("有新通知马上返回", w["items"][0]["title"] == "新的" and time.time() - t0 < 2, w); E2 = S.Events(); ok("重启后编号接着走", E2.n == E.n and len(E2.items) == len(E.items))
# ---------- 固定自动做的事 ----------
au = lambda: [(x["state"], x["ok"]) for x in K.auto(at("2026-12-25 13:00"))]; w = lambda p, d: open(p, "w").write(json.dumps(d))
S.save("context.json", {"conv": "c1", "tokens": 40000}); E.memo.clear(); E.put(); ok("什么记录都没有也不出错", au() == [("上次：还没有过", True), ("还不用，长度到了 50%", True)], au())
w(K.MEMORY, {"done": "2026-12-24"}); E.memo["compact"] = {"at": at("2026-12-25 11:00")}; E.put(); ok("显示上次的结果", [x[0] for x in au()] == ["上次：昨天", "还不用，长度到了 50%；上次：今天"], au())
w(K.MEMORY, {"done": "2026-12-20", "try_day": "2026-12-25", "tries": 3}); ok("没成功会标出来", au()[0] == ("今天没成功，明天再试", False), au())
# ---------- 工具 ----------
q = [{"id": 1, "method": "initialize", "params": {"protocolVersion": "2025-06-18"}}, {"method": "notifications/initialized"}, {"id": 2, "method": "tools/list"}, {"id": 3, "method": "tools/call", "params": {"name": "remind", "arguments": {"text": "工具加的", "repeat": "daily", "time": "7:30"}}}, {"id": 4, "method": "tools/call", "params": {"name": "schedule", "arguments": {"text": "x", "time": "99"}}}]
o = [json.loads(l) for l in subprocess.run(["/usr/bin/python3", "-B", SRC + "/tasks.py", "mcp"], input="\n".join(map(json.dumps, q)), capture_output=True, text=True).stdout.splitlines()]; ok("工具能用", [x["id"] for x in o] == [1, 2, 3, 4] and "每天 07:30" in o[2]["result"]["content"][0]["text"] and o[3]["result"].get("isError"), o)
rows = [u(0, "每周五看一次"), {"step_index": 1, "type": "PLANNER_RESPONSE", "tool_calls": [{"name": "call_mcp_tool", "args": {"ServerName": '"tasks"', "ToolName": '"schedule"', "Arguments": json.dumps({"name": "周报", "text": "做这个", "repeat": "weekly", "time": "17:00", "days": "5"})}}]}]; g = S.approval("c1", rows, "x: tasks/schedule"); ok("手机上能看清要加什么", g["fields"] == [["名字", "周报"], ["时间", "每周五 17:00"], ["到点做什么", "做这个"]], g)
log = T + "/log.txt"; print(open(log).read() if os.path.exists(log) else "", end=""); shutil.rmtree(T); print("失败", bad, "项"); sys.exit(bool(bad))
