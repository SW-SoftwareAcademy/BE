"""Java 구현이 쓰는 프롬프트 원문·스키마와, Java 테스트가 비교할 기대값을 정답 코드에서 뽑는다.

- src/main/resources/jogakbichaek/: main-system.txt, precheck-system.txt, main-schema.json, precheck-schema.json
- src/test/resources/jogakbichaek/expectations.json: 시험 기획 26개의 점검 결과·항목 고르기·조립한 user 메시지,
  가짜 GPT 출력(prompt_fixtures)의 검증 결과
- src/test/resources/jogakbichaek/fixtures/: prompt_fixtures 사본

usage: python -I export_java_fixtures.py   (data-processor/reference 안에서)
"""
import copy, json, os, shutil, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from input_guard import check as guard
import build_prompt as bp  # noqa: E402
from check_rules import evaluate, load_genre, RESOURCES  # noqa: E402

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
MAIN_RES = RESOURCES
TEST_RES = os.path.join(ROOT, "src", "test", "resources", "jogakbichaek")
os.makedirs(MAIN_RES, exist_ok=True)
os.makedirs(os.path.join(TEST_RES, "fixtures"), exist_ok=True)


def write(path, text):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


write(os.path.join(MAIN_RES, "main-system.txt"), bp.SYSTEM_MAIN)
write(os.path.join(MAIN_RES, "precheck-system.txt"), bp.SYSTEM_PRECHECK)
write(os.path.join(MAIN_RES, "main-schema.json"), json.dumps(bp.MAIN_SCHEMA, ensure_ascii=False, indent=2) + "\n")
write(os.path.join(MAIN_RES, "precheck-schema.json"), json.dumps(bp.PRECHECK_SCHEMA, ensure_ascii=False, indent=2) + "\n")

seg = json.load(open(os.path.join(RESOURCES, "segments.json"), encoding="utf-8"))
genre = load_genre()
plans = json.load(open(os.path.join(HERE, "test_plans.json"), encoding="utf-8"))["plans"]
cases = []
for plan in plans:
    res, r10 = evaluate(seg, plan, genre)
    case = {"plan": plan, "hits": res, "r10": r10}
    if any(c in bp.COUNTRY_KO for c in plan["countries"]):
        built = bp.build(plan, seg, genre)
        case["highlights"] = [h["id"] for _, h in built["highlights"]]
        case["countries"] = {c: [h["id"] for h in items] for c, items in built["countries"].items()}
        case["languages"] = built["languages"]
        case["userMessage"] = built["messages"][1]["content"]
        case["precheckUserMessage"] = bp.build_precheck(plan)["messages"][1]["content"]
    cases.append(case)

adversarial = json.load(open(os.path.join(ROOT, "data-processor", "eval", "adversarial_plans.json"), encoding="utf-8"))["plans"]
guards = []
for source in plans + adversarial:
    plan = dict(source)
    plan.setdefault("concept", plan["description"])
    guards.append({"plan": plan, "error": guard(plan)})
write(os.path.join(TEST_RES, "guard-expectations.json"), json.dumps(guards, ensure_ascii=False, indent=1) + "\n")

system_full = bp.build(plans[0], seg, genre)["messages"][0]["content"]
validations = []
# Mutated quality fixture also fixes cross-language ordering and all new quality rules.
quality = json.load(open(os.path.join(HERE, "prompt_fixtures", "T21_ok.json"), encoding="utf-8"))
quality = copy.deepcopy(quality)
quality["planning"] = "확실히 성공할 ポーズ 상품이다."
quality["highlights"][1]["text"] = quality["highlights"][0]["text"]
for advice in quality["conceptAdvices"]:
    advice["text"] = "예쁜 상품으로 구성해요."
write(os.path.join(HERE, "prompt_fixtures", "T21_quality_bad.json"), json.dumps(quality, ensure_ascii=False, indent=2) + "\n")
for fixture, plan_id, kind in (("T21_ok.json", "T21", "main"), ("T21_bad.json", "T21", "main"),
                               ("T21_quality_bad.json", "T21", "main"),
                               ("T08_precheck_ok.json", "T08", "precheck"), ("T21_precheck_bad.json", "T21", "precheck")):
    plan = bp.load_plan(plan_id)
    out = json.load(open(os.path.join(HERE, "prompt_fixtures", fixture), encoding="utf-8"))
    if kind == "main":
        errors = bp.validate(out, bp.build(plan, seg, genre), plan)
    else:
        errors = bp.validate_precheck(out, plan, bp.build_precheck(plan))
    validations.append({"fixture": fixture, "planId": plan_id, "kind": kind, "errors": errors})
    shutil.copyfile(os.path.join(HERE, "prompt_fixtures", fixture), os.path.join(TEST_RES, "fixtures", fixture))

write(os.path.join(TEST_RES, "expectations.json"), json.dumps(
    {"promptVersion": bp.PROMPT_VERSION, "systemMessage": system_full, "cases": cases, "validations": validations},
    ensure_ascii=False, indent=1) + "\n")
print(f"exported: {len(cases)} cases, {len(validations)} validations")
