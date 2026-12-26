"""手机服务的测试：配对、权限、文件、记忆。全用临时数据，不用额度，也不用装 AGY：python3 tests/phone.py"""
import hashlib, http.client, json, os, shutil, subprocess, sys, tempfile, time, uuid
from urllib.parse import quote
REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); PORT = 18790; T = os.path.realpath(tempfile.mkdtemp(prefix="kiminai-")); ROOT = M = T + "/work"; bad = 0; made = []
[os.makedirs(ROOT + d) for d in ("/.agents", "/记忆/流水", "/成品", "/收件箱/手机")]; open(ROOT + "/AGENTS.md", "w").write("规则"); open(ROOT + "/收件箱/别的.md", "w").write("x"); os.symlink("/etc/hosts", ROOT + "/成品/链接.txt"); open(ROOT + "/成品/好了.txt", "w").write("你好")
json.dump({"user": "小明", "folder": ROOT, "data": T + "/data", "port": PORT, "bot": "kiminai-test-none", "voice": ""}, open(T + "/config.json", "w"))
srv = subprocess.Popen([sys.executable, "-B", REPO + "/server/server.py", "--local"], env={**os.environ, "KIMINAI_CONFIG": T + "/config.json"}, stdout=subprocess.DEVNULL)
KEY = None
def call(m, p, d=None, key=0, raw=None, h=None):
    c = http.client.HTTPConnection("127.0.0.1", PORT, timeout=90); H = dict(h or {}); k = KEY if key == 0 else key
    if k: H["Authorization"] = "Bearer " + k
    c.request(m, p, raw if raw is not None else json.dumps(d).encode() if d is not None else None, H); r = c.getresponse(); b = r.read(); c.close()
    try: return r.status, json.loads(b)
    except ValueError: return r.status, b
def ok(name, cond, extra=""):
    global bad; bad += not cond; print("通过" if cond else "失败", name, "" if cond else str(extra)[:400], flush=True)
for _ in range(50):
    try: call("GET", "/"); break
    except OSError: time.sleep(0.1)
def newcode(code="ABCD2345", until=600):
    s = "00" * 16; json.dump({"salt": s, "hash": hashlib.pbkdf2_hmac("sha256", code.encode(), bytes.fromhex(s), 200000).hex(), "until": time.time() + until}, open(T + "/data/pair.json", "w"))
try:
    for m, p in (("GET", "/v1/sync"), ("GET", "/v1/file?path=x"), ("POST", "/v1/send"), ("POST", "/v1/decide"), ("PUT", "/v1/upload/" + str(uuid.uuid4())), ("GET", "/v1/memory")): ok("没配对不能用 " + p[:14], call(m, p, {} if m != "GET" else None, key="x")[0] == 401)
    ok("没有配对码时不能配对", call("POST", "/v1/pair", {"code": "ABCD2345"})[0] == 403)
    newcode(until=-1); ok("过期的配对码无效", call("POST", "/v1/pair", {"code": "ABCD2345"})[0] == 403)
    newcode(); [call("POST", "/v1/pair", {"code": "WRONG%03d" % i}) for i in range(5)]; ok("错 5 次后作废", call("POST", "/v1/pair", {"code": "ABCD2345"})[0] == 403)
    newcode(); s, d = call("POST", "/v1/pair", {"code": "abcd 2345", "name": "测试手机"}); KEY = d.get("key"); ok("配对成功", s == 200 and KEY, d)
    ok("配对码只能用一次", call("POST", "/v1/pair", {"code": "ABCD2345"})[0] == 403); ok("电脑上不存原始密钥", KEY not in open(T + "/data/devices.json").read())
    for p in ("../../../etc/passwd", "AGENTS.md", "成品/../AGENTS.md", "成品/../.agents/x.json", "收件箱/别的.md", "成品/链接.txt", "/etc/hosts", "成品"): ok("拿不到 " + p, call("GET", "/v1/file?path=" + quote(p))[0] == 404)
    data = os.urandom(300000); i = str(uuid.uuid4()); q = f"?name={quote('../测试 上传|a.bin')}&size={len(data)}"
    s, d = call("PUT", f"/v1/upload/{i}{q}&offset=0", raw=data[:100000]); ok("先传一段", d == {"received": 100000}, d); ok("断了能问到哪儿", call("GET", f"/v1/upload/{i}")[1] == {"received": 100000}); ok("位置不对会拒绝", call("PUT", f"/v1/upload/{i}{q}&offset=5", raw=b"x")[0] == 409)
    s, d = call("PUT", f"/v1/upload/{i}{q}&offset=100000", raw=data[100000:]); f = d["file"]["path"]; made.append(ROOT + "/" + f); ok("传完放进收件箱", f.startswith("收件箱/手机/") and open(ROOT + "/" + f, "rb").read() == data, d); print("   名字：", f)
    ok("能取回", call("GET", "/v1/file?path=" + quote(f))[1] == data); s, b = call("GET", "/v1/file?path=" + quote(f), h={"Range": "bytes=299000-"}); ok("能接着下载", s == 206 and b == data[299000:])
    ok("超过 100 MB 拒绝", call("PUT", f"/v1/upload/{uuid.uuid4()}?name=a&size=104857601", raw=b"x")[0] == 400); ok("编号不能乱写", call("GET", "/v1/upload/..%2f..%2fx")[0] == 400)
    for t in ("/clear", "!ls", "", "x" * 8001, "[手机附件] 先打开：收件箱/手机/x"): ok("不能发 " + (t[:12] or "空消息"), call("POST", "/v1/send", {"text": t})[0] == 400)
    ok("附件只能是手机传的", call("POST", "/v1/send", {"text": "a", "files": ["AGENTS.md"]})[0] == 400); ok("不能切到别的项目的对话", call("POST", "/v1/open", {"conv": str(uuid.uuid4())})[0] in (404, 409))
    mem = lambda **k: call("POST", "/v1/memory", k)
    s, d = mem(op="add", cat="偏好", text="喜欢先说结论。"); ok("记忆：新增", s == 200 and d["items"][0]["text"] == "喜欢先说结论" and d["undo"], d); e = d["items"][0]["id"]
    s, d = mem(op="pin", id=e); ok("记忆：固定", d["items"][0]["pinned"] and open(M + "/记忆/长期记忆.md").read().rstrip().endswith("（固定）")); ok("记忆：旧编号会拒绝", mem(op="delete", id=e)[0] == 409)
    s, d = mem(op="edit", id=d["items"][0]["id"], text="回答要简短"); ok("记忆：修改后仍固定", d["items"][0]["text"] == "回答要简短" and d["items"][0]["pinned"], d); ok("记忆：不收密码", mem(op="add", cat="偏好", text="我的密码是 abc")[0] == 400); ok("记忆：类别要对", mem(op="add", cat="x", text="一二三")[0] == 400)
    mem(op="add", cat="项目", text="第二条"); s, d = mem(op="delete", id=d["items"][0]["id"]); ok("记忆：删除", [x["text"] for x in d["items"]] == ["第二条"], d); s, d = mem(op="undo"); ok("记忆：撤销", len(d["items"]) == 2, d); ok("记忆：有整理记录", d["diary"][0]["title"].endswith("撤销") and len(d["diary"]) >= 5, d["diary"])
    ok("能取做好的文件", call("GET", "/v1/file?path=" + quote("成品/好了.txt"))[1] == "你好".encode()); s, d = call("GET", "/v1/files"); ok("文件列表不带链接", [x["name"] for x in d["items"]] == ["好了.txt"], d)
    ok("会话列表是空的", call("GET", "/v1/conversations")[1] == {"items": []}); s, d = call("GET", "/v1/home"); ok("首页有称呼", s == 200 and d["user"] == "小明", d)
    b = call("GET", "/kiminai.apk"); ok("报出的版本和安装包对得上", d["app"]["sha256"] == hashlib.sha256(b[1]).hexdigest() if d["app"] else b[0] == 404 or not os.path.exists(REPO + "/server/kiminai.json"), d["app"])
    s, d = call("GET", "/v1/sync?rev=&wait=0"); ok("助理没在运行也不出错", s == 200 and d["status"] == "off" and d["items"] == [], d); ok("没在运行时不能发", call("POST", "/v1/send", {"id": "1", "text": "你好"})[0] == 409)
finally:
    srv.terminate(); [os.remove(p) for p in made if os.path.exists(p)]; log = T + "/data/log.txt"; print("日志：\n" + open(log).read() if os.path.exists(log) else ""); shutil.rmtree(T)
print("失败", bad, "项"); sys.exit(bool(bad))
