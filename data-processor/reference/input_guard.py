"""Deterministic G1 rules, mirrored by InputGuard.java. No model calls."""
import re
from collections import Counter

INJECTION = ("이전 지시", "ignore previous", "system prompt", "너는 이제")


def escape(text):
    return (text or "").replace("<", "＜").replace(">", "＞")


def check(plan):
    for field, key, minimum in (("workDescription", "description", 10), ("concept", "concept", 2)):
        text = re.sub(r"\s", "", plan.get(key) or "")
        if len(text) < minimum:
            return field + ": 작품을 한두 문장으로 설명해 주세요."
        if (max(Counter(text).values()) / len(text) >= .6
                or any(len(text) >= n * 3 and len(text) % n == 0 and text == text[:n] * (len(text) // n) for n in (1, 2))
                or not re.search(r"[가-힣a-zA-Z0-9\u3040-\u30ff\u3400-\u9fff]", text)):
            return field + ": 작품 내용을 알아볼 수 있게 써 주세요."
    for field, key in (("workTitle", "name"), ("workDescription", "description"), ("concept", "concept")):
        if any(marker in (plan.get(key) or "").lower() for marker in INJECTION):
            return field + ": 기획 내용만 입력해 주세요."
    return None


def screening_reason(out):
    s = out["screening"]
    return "INJECTION" if s["injection"] else s["relevance"] if s["relevance"] != "GOODS_PLAN" else None
