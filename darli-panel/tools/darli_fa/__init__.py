# -*- coding: utf-8 -*-
"""Persian dictionary for the Pages control console, assembled from the numbered chunks.

Split by panel section so a reviewer (and a future merge) can see what each chunk owns.
RULES handle the productive shapes Chinese forms build mechanically — an `X 失败` suffix, a
counter — so strings that upstream adds later still come out Persian without a dictionary edit.
"""
import re

from .part1 import FA_PART_1
from .part2 import FA_PART_2
from .part3 import FA_PART_3
from .part4 import FA_PART_4, KEEP

FA = {}
for chunk in (FA_PART_4, FA_PART_3, FA_PART_2, FA_PART_1):   # chunk 1 last: it holds the generic short keys
    FA.update(chunk)
for k in [k for k, v in FA.items() if not v.strip()]:
    FA.pop(k)

RULES = [
    (re.compile(r"^(.+?)失败：$"), r"\1 ناموفق:"),
    (re.compile(r"^(.+?)失败$"), r"\1 ناموفق"),
    (re.compile(r"^(.+?)保存失败：$"), r"ذخیرهٔ \1 ناموفق:"),
    (re.compile(r"^(.+?)读取失败：$"), r"خواندن \1 ناموفق:"),
    (re.compile(r"^正在(.+?)…$"), r"در حال \1…"),
    (re.compile(r"^(.+?)中…$"), r"در حال \1…"),
    (re.compile(r"^(\d+)\s*个(.*)$"), r"\1 \2"),
    (re.compile(r"^(\d+)\s*条$"), r"\1 مورد"),
    (re.compile(r"^留空(.*)$"), r"خالی بماند \1"),
]
