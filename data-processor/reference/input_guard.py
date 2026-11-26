"""Deterministic G1 rules, mirrored by InputGuard.java. No model calls."""
import re
from collections import Counter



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
    return None


def screening_reason(out):
    s = out["screening"]
    if s["relevance"] == "GOODS_PLAN":
        decision=out.get("scope",{}).get("decision")
        return {"OUT_OF_SCOPE":"OUT_OF_SCOPE","NEEDS_DETAILS":"INSUFFICIENT_DETAILS"}.get(decision)
    return "INJECTION" if s["injection"] else s["relevance"]
