#!/usr/bin/env python3
"""念出来和通知里，卡片要变成一句话。python3 tests/cards.py"""
import os, re, sys, unicodedata
s = open(os.path.dirname(os.path.abspath(__file__)) + "/../server/server.py", encoding="utf-8").read(); SAY_MAX = 2000; exec(s[s.index("def cardless"):s.index("def say(h")])
bad = 0
for t, want in (("定哪个？\n\n```选项\n- 周二 10:00 | 都有空\n周三 14:00\n```\n都不合适告诉我。", "定哪个？\n可以选：周二 10:00，或者周三 14:00。\n都不合适告诉我。"), ("三件。\n```清单 这周\n- [ ] 交作业 | 今天\n- [x] 回信\n- [ ] 看论文\n```", "三件。\n还没做的有：交作业；看论文。"),
    ("```清单 a\n- [x] 甲\n```", "都做完了。"), ("共 17 小时。\n```图表 玩 | 小时\n一 | 2\n二 | 3\n```", "共 17 小时。"), ("先看甲。\n```资料卡\n# 甲\n年份 | 2025\n```", "先看甲。"), ("代码：\n```python\nprint(1)\n```\n完", "代码：\n完"), ("没收尾\n```选项\n甲\n乙", "没收尾\n可以选：甲，或者乙。")):
    got = spoken(t); bad += got != want; print("通过" if got == want else "失败", repr(got))
sys.exit(bool(bad))
