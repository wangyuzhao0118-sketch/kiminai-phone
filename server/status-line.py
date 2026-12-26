#!/usr/bin/env python3
"""基米奈 底部的状态行：从标准输入读 AGY 给的 JSON，打印一行。
顺便把对话长度和剩余额度记给手机服务：太长时它会在空闲时压缩，额度快用完时先不做定时任务，重新启动时接着这段对话。"""
import json, os, sys, time
sys.dont_write_bytecode = True
import conf
D, A, W, R = "\033[2m", "\033[38;5;110m", "\033[38;5;179m", "\033[0m"
try: j = json.load(sys.stdin)
except ValueError: j = {}
try:
    d = conf.DATA; c = j.get("context_window") or {}
    if j.get("conversation_id"):
        with open(d + "/context.json.new", "w") as f: json.dump({"conv": j["conversation_id"], "tokens": c.get("total_input_tokens") or 0, "quota": j.get("quota") or {}, "at": int(time.time())}, f)
        os.replace(d + "/context.json.new", d + "/context.json")
except (OSError, TypeError): pass
parts = [f"{W}等你确认{R}" if j.get("tool_confirmation_pending") else f"{A}●{R} 基米奈"]
print(f"{D} · {R}".join(parts))
