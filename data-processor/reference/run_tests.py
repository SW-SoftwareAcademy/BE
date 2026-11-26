"""테스트 기획서 전체를 점검 규칙에 돌리고, 규칙별 발동률과 기획서별 차이를 요약한다.

usage: python -I run_tests.py <segments.json> <test_plans.json> <report.txt> <scoring_sheet.csv>
"""
import collections, csv, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # 같은 폴더의 check_rules만 쓴다
from check_rules import evaluate  # noqa: E402

seg = json.load(open(sys.argv[1], encoding="utf-8"))
plans = json.load(open(sys.argv[2], encoding="utf-8"))["plans"]
names = {k: v["countryNameKo"] for k, v in seg["countries"].items()}
names.update({"US": "미국", "TH": "태국"})

rows, fired = [], collections.defaultdict(collections.Counter)
appear = collections.Counter()
signatures = collections.defaultdict(set)
plan_count = collections.defaultdict(list)
lines = []
for p in plans:
    res, r10 = evaluate(seg, p)
    lines.append(f"{p['id']} {p['name']} ({p['purpose']})")
    for code, hits in res.items():
        appear[code] += 1
        sig = tuple(sorted(f"{h['rule']}:{h['level']}:{(h.get('evidence') or {}).get('metric', '')}" for h in hits))
        signatures[code].add(sig)
        for h in hits:
            fired[code][f"{h['rule']} {h['level']}"] += 1
        tag = ", ".join(f"{h['rule']}{h['level'][0]}" for h in hits) or "-"
        plan_n = sum(1 for h in hits if h.get("scope") == "plan")
        plan_count[code].append(plan_n)
        lines.append(f"   {names.get(code, code)}: {tag}  [기획서 반응 {plan_n}개]")
        for sec in ("이 기획의 핵심 3가지", "3. 콘셉트 개선"):  # 추천 나라 카드는 DEC-015로 제외
            rows.append([p["id"], p["name"], names.get(code, code), sec, ", ".join(h["id"] for h in hits if h.get("id"))])
    lines.append(f"   공통: R10{r10['level'][0]} {r10['hint']}")
    for sec in ("1. 기획 분석", "4. 한국 문화 모티브", "5. 수량·가격 한 줄", "6. 해외 판매 문구"):
        rows.append([p["id"], p["name"], "공통", sec, "R10" if sec.startswith("5") else ""])

out = ["# 테스트 기획서 실행 결과", "(레벨 약어: 주=주의, 좋=좋음, 정=정보, 참=참고, 자=자료 없음)", ""] + lines + ["", "# 나라별 규칙 발동 횟수"]
for code in sorted(fired, key=lambda c: -appear[c]):
    n = appear[code]
    pc = plan_count[code]
    out.append(f"{names.get(code, code)} (등장 {n}회, 서로 다른 항목 조합 {len(signatures[code])}개, "
               f"기획서 반응 항목 최소 {min(pc)} · 평균 {sum(pc) / len(pc):.1f} · 최대 {max(pc)})")
    for k, v in sorted(fired[code].items()):
        flag = "  ← 항상 걸림" if v == n and not k.startswith("R3") else ""
        out.append(f"   {k}: {v}/{n}{flag}")
open(sys.argv[3], "w", encoding="utf-8").write("\n".join(out) + "\n")

with open(sys.argv[4], "w", encoding="utf-8-sig", newline="") as f:
    w = csv.writer(f)
    w.writerow(["케이스", "기획서", "나라", "화면 칸", "넘긴 근거 id", "구체성(1-5)", "근거 정확성(1-5)",
                "기획서 반영(1-5)", "실행 가능성(1-5)", "자연스러움(1-5)", "다른 케이스와 비슷함(O/X)", "자동 검사 통과(O/X)", "메모"])
    w.writerows(rows)
print(len(plans), "plans,", len(rows), "scoring rows")
