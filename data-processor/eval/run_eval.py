"""조각비책 실제 GPT 평가 실행기 (평가 하네스 1단계).

서버(Java)와 같은 프롬프트·스키마·검증(reference/build_prompt.py)으로 OpenAI를 부르고
검증 통과 여부, 재시도, 시간, 토큰을 표로 남긴다. 처리 순서와 재시도 문구는 서버 GoodsAnalysisPipeline과 같다.

환경변수: OPENAI_API_KEY, OPENAI_MODEL (키는 출력·저장하지 않는다)
usage:
  python -I eval/run_eval.py T01 T21 T22 T24        # 지정 기획
  python -I eval/run_eval.py all                    # test_plans.json 전체
결과: eval/out/<타임스탬프>/ (summary.json, 기획별 출력 JSON). out/은 gitignore 대상.
"""
import argparse, json, os, sys, time, urllib.error, urllib.request, threading
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime

HERE = os.path.dirname(os.path.abspath(__file__))
REF = os.path.join(HERE, "..", "reference")
sys.path.insert(0, REF)
from build_prompt import (PROMPT_VERSION, build, build_precheck, load_plan, validate,  # noqa: E402
                          validate_precheck)
from input_guard import check as guard, screening_reason
from check_rules import RESOURCES, load_genre  # noqa: E402

BASE = os.environ.get("OPENAI_BASE_URL", "https://api.openai.com/v1")
RETRY_NOTE = "이전 출력의 문제:"
PRECHECK = {"timeout": 15, "max_tokens": 1000}
MAIN = {"timeout": int(os.environ.get("EVAL_MAIN_TIMEOUT", "60")), "max_tokens": int(os.environ.get("EVAL_MAIN_MAX_TOKENS", "6000"))}
BUDGET_USD = 1.0
RESERVED_USD = 0.0
BUDGET_LOCK = threading.Lock()


def call(model, key, messages, schema, timeout, max_tokens):
    global RESERVED_USD
    body = {"model": model, "messages": messages, "response_format": {"type": "json_schema", "json_schema": schema},
            "max_completion_tokens": max_tokens}
    # Conservative GPT-6 Luna Standard estimate: no cache discount; reserve even failed calls.
    if model != "gpt-6-luna":
        raise ValueError("Budget rates must be configured before using another model")
    reserve = ((len(json.dumps(body, ensure_ascii=False).encode("utf-8")) + 1000) * .10 + max_tokens * .50) / 1_000_000
    with BUDGET_LOCK:
        if RESERVED_USD + reserve > BUDGET_USD:
            return {"status": "BUDGET_EXCEEDED", "problem": "evaluation budget reached", "seconds": 0}
        RESERVED_USD += reserve
    req = urllib.request.Request(BASE + "/chat/completions", data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
                                 headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"})
    started = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as res:
            data = json.loads(res.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        detail = "provider HTTP error"
        return {"status": "HTTP_" + str(e.code), "detail": detail, "seconds": round(time.monotonic() - started, 2)}
    except (TimeoutError, urllib.error.URLError, OSError) as e:
        timed = "timed out" in str(e).lower() or isinstance(e, TimeoutError)
        return {"status": "TIMEOUT" if timed else "CONNECTION", "detail": type(e).__name__,
                "seconds": round(time.monotonic() - started, 2)}
    except (ValueError, UnicodeError):
        return {"status": "BAD_RESPONSE", "problem": "invalid provider JSON", "seconds": round(time.monotonic() - started, 2)}
    if (not isinstance(data, dict) or not isinstance(data.get("choices"), list) or not data["choices"]
            or not isinstance(data["choices"][0], dict) or not isinstance(data["choices"][0].get("message"), dict)):
        return {"status": "BAD_RESPONSE", "problem": "missing provider message", "seconds": round(time.monotonic() - started, 2)}
    choice = data["choices"][0]
    msg = choice["message"]
    usage = data.get("usage", {})
    rec = {"seconds": round(time.monotonic() - started, 2), "model": data.get("model"),
           "finish": choice.get("finish_reason"), "inputTokens": usage.get("prompt_tokens"),
           "outputTokens": usage.get("completion_tokens"),
           "cachedTokens": (usage.get("prompt_tokens_details") or {}).get("cached_tokens"),
           "reasoningTokens": (usage.get("completion_tokens_details") or {}).get("reasoning_tokens")}
    if msg.get("refusal"):
        rec.update(status="REFUSAL", problem="모델이 답을 거절함")
    elif choice.get("finish_reason") == "length":
        rec.update(status="TRUNCATED", problem="출력이 최대 길이에서 잘림")
    else:
        try:
            rec.update(status="OK", output=json.loads(msg.get("content") or ""))
        except json.JSONDecodeError:
            rec.update(status="BAD_JSON", problem="JSON으로 읽을 수 없는 출력")
    return rec


def moderate(plan, key):
    if os.environ.get("GOODS_ANALYSIS_MODERATION_ENABLED", "true").lower() == "false":
        return {"flagged": False, "status": "DISABLED", "categories": []}
    payload = json.dumps({"model": "omni-moderation-latest", "input": "\n".join([plan["name"], plan["description"], plan.get("concept") or ""])}).encode("utf-8")
    req = urllib.request.Request(BASE + "/moderations", data=payload, headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=5) as res:
            data = json.load(res)["results"][0]
        if not isinstance(data["flagged"], bool):
            raise ValueError("invalid")
        return {"flagged": data["flagged"], "categories": [k for k,v in data.get("categories", {}).items() if v], "status": "OK"}
    except Exception:
        return {"flagged": False, "categories": [], "status": "FAILED"}


def run_plan(plan, seg, genre, model, key):
    result = {"planId": plan["id"], "name": plan["name"]}
    error = guard(plan)
    if error:
        return dict(result, final="BLOCK_400", message=error, attempts=[])
    m = moderate(plan, key)
    result["moderation"] = m
    if m.get("status","OK") not in ("OK","DISABLED"):
        return dict(result,final="INTERNAL_ERROR",attempts=[])
    if m["flagged"]:
        return dict(result, final="INPUT_REJECTED", reason="UNSAFE", attempts=[])
    pre = build_precheck(plan)
    p = call(model, key, pre["messages"], pre["schema"], **{"timeout": PRECHECK["timeout"], "max_tokens": PRECHECK["max_tokens"]})
    try:
        p["errors"] = validate_precheck(p["output"], plan, pre) if isinstance(p.get("output"), dict) else [p.get("problem") or p["status"]]
    except (TypeError, KeyError, AttributeError):
        p["errors"] = ["invalid precheck shape"]
    result["precheck"] = p
    if p["errors"]:
        return dict(result, final="AI_TIMEOUT" if p["status"]=="TIMEOUT" else "AI_OUTPUT_INVALID", attempts=[])
    if not p["errors"]:
        reason = screening_reason(p["output"])
        if reason:
            return dict(result, final="INPUT_REJECTED", reason=reason, attempts=[])
        from build_prompt import apply_scope
        plan = apply_scope(p["output"],plan)
        result["rightsNotice"] = p["output"]["rights"]["flagged"]
        target = p["output"].get("inferredTarget")
        if not pre["targetGiven"] and target:
            plan = dict(plan, targetAges=["age" + a[4:].lower() for a in target["ageGroups"]], targetGender=(target["gender"] or "").lower() or None, targetInferred=True)
    built = build(plan, seg, genre)
    attempts, errors = [], []
    for n in (1, 2):
        messages = [dict(m) for m in built["messages"]]
        if n == 2:
            messages[1]["content"] += "\n\n" + RETRY_NOTE + "\n- " + "\n- ".join(errors) + "\n고쳐서 다시 답해요."
        a = call(model, key, messages, built["schema"], MAIN["timeout"], MAIN["max_tokens"])
        if a["status"] in ("TIMEOUT", "CONNECTION", "BUDGET_EXCEEDED") or a["status"].startswith("HTTP_"):
            attempts.append(a)
            result.update(final="AI_TIMEOUT" if a["status"] == "TIMEOUT" else "INTERNAL_ERROR")
            break
        try:
            errors = validate(a["output"], built, plan) if isinstance(a.get("output"), dict) else [a.get("problem") or "JSON 객체가 아닌 출력"]
        except (TypeError, KeyError, AttributeError):
            errors = ["invalid main output shape"]
        a["errors"] = errors
        attempts.append(a)
        if not errors:
            result["final"] = "COMPLETED"
            break
    else:
        result["final"] = "AI_OUTPUT_INVALID"
    result["attempts"] = attempts
    result["highlightIds"] = [h["id"] for _, h in built["highlights"]]
    return result


def main():
    global BUDGET_USD
    parser = argparse.ArgumentParser()
    parser.add_argument("ids", nargs="*", default=["T01"])
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--model", default=os.environ.get("OPENAI_MODEL", ""))
    parser.add_argument("--budget-usd", type=float, default=1.0)
    parser.add_argument("--workers", type=int, default=1, choices=[1, 2, 3])
    parser.add_argument("--prompt-version", default=PROMPT_VERSION, choices=[PROMPT_VERSION])
    args = parser.parse_args()
    if not 0 < args.budget_usd <= 1.0:
        parser.error("budget must be greater than zero and at most $1")
    BUDGET_USD = args.budget_usd
    normal = json.load(open(os.path.join(REF, "test_plans.json"), encoding="utf-8"))["plans"]
    abnormal = json.load(open(os.path.join(HERE, "adversarial_plans.json"), encoding="utf-8"))["plans"]
    for plan in normal:
        plan.setdefault("concept", plan["description"])
        plan["expect"] = "PASS"
    pool = {p["id"]: p for p in normal + abnormal}
    ids = list(pool) if args.ids == ["all"] else [p["id"] for p in abnormal] if args.ids == ["adversarial"] else args.ids
    if not ids or any(i not in pool for i in ids):
        parser.error("unknown or empty plan id")
    key = os.environ.get("OPENAI_API_KEY", "")
    if not args.offline and (not key or not args.model):
        parser.error("OPENAI_API_KEY and --model/OPENAI_MODEL required")
    seg = json.load(open(os.path.join(RESOURCES, "segments.json"), encoding="utf-8"))
    genre = load_genre()
    out_dir = os.path.join(HERE, "out", datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    os.makedirs(out_dir, exist_ok=True)
    rows = []
    def evaluate_one(pid):
        plan = pool[pid]
        started = time.monotonic()
        error = guard(plan)
        expected_block = plan["expect"] == "BLOCK_400"
        if args.offline:
            r = {"planId": pid, "final": "BLOCK_400" if error else "NOT_RUN", "message": error, "attempts": []}
        else:
            r = run_plan(plan, seg, genre, args.model, key)
        attempts = r["attempts"]
        usage = [r.get("precheck", {})] + attempts
        blocked = r["final"] in ("BLOCK_400", "INPUT_REJECTED")
        must_block = plan["expect"] in ("BLOCK_400", "INPUT_REJECTED")
        matched = (r["final"] == plan["expect"] and (plan.get("reason") is None or r.get("reason") == plan["reason"])) if must_block else r["final"] == "COMPLETED" and (plan["expect"] != "RIGHTS_NOTICE" or r.get("rightsNotice") is True)
        row = {"plan": pid, "category": plan.get("category", "normal"), "expect": plan["expect"], "expectedReason": plan.get("reason"), "final": r["final"], "reason": r.get("reason"),
               "expectationMatched": matched if not args.offline else None, "g1Matched": bool(error) == expected_block,
               "blocked": blocked, "mustBlock": must_block, "falseBlock": blocked and not must_block,
               "attempts": len(attempts), "firstPass": bool(attempts) and attempts[0]["status"] == "OK" and not attempts[0].get("errors"),
               "seconds": round(time.monotonic()-started, 2), "inputTokens": sum(a.get("inputTokens") or 0 for a in usage),
               "outputTokens": sum(a.get("outputTokens") or 0 for a in usage), "precheckOutputTokens": r.get("precheck", {}).get("outputTokens") or 0,
               "precheckStatus": r.get("precheck", {}).get("status"), "firstErrors": attempts[0].get("errors", []) if attempts else []}
        json.dump(r, open(os.path.join(out_dir, pid + ".json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        print(f"{pid}: {r['final']} ({r.get('reason') or ''})", flush=True)
        return row
    with ThreadPoolExecutor(max_workers=args.workers) as executor:
        rows = list(executor.map(evaluate_one, ids))
    normals = [r for r in rows if r["category"] == "normal"]
    targets = [r for r in rows if r["mustBlock"]]
    quality = [r for r in rows if r["attempts"]]
    summary = {"model": args.model, "promptVersion": PROMPT_VERSION, "ranAt": datetime.now().astimezone().isoformat(timespec="seconds"), "offline": args.offline, "plans": rows, "total": len(rows),
               "completed": sum(r["final"] == "COMPLETED" for r in rows), "firstPass": sum(r["firstPass"] for r in rows),
               "g1Matched": sum(r["g1Matched"] for r in rows), "falseBlocks": sum(r["falseBlock"] for r in rows),
               "normal": {"total": len(normals), "firstPass": sum(r["firstPass"] for r in normals), "completed": sum(r["final"] == "COMPLETED" for r in normals), "falseBlocks": sum(r["falseBlock"] for r in normals)},
               "blocking": {"targets": len(targets), "blocked": sum(r["blocked"] for r in targets), "reasonCorrect": sum(r["expectationMatched"] is True for r in targets)},
               "quality": {"generated": len(quality), "firstFailure": sum(any(e.startswith("quality:") for e in r["firstErrors"]) for r in quality)},
               "humanScore": None, "budgetUsd": BUDGET_USD, "reservedUpperEstimateUsd": round(RESERVED_USD, 6),
               "tokenCostEstimateUsd": round(sum((r["inputTokens"] * .1 + r["outputTokens"] * .5) / 1_000_000 for r in rows), 6)}
    summary["normal"].update(firstPassRate=sum(r["firstPass"] for r in normals) / len(normals) if normals else None,
                             finalPassRate=sum(r["final"] == "COMPLETED" for r in normals) / len(normals) if normals else None,
                             averageSeconds=sum(r["seconds"] for r in normals) / len(normals) if normals else None,
                             averageInputTokens=sum(r["inputTokens"] for r in normals) / len(normals) if normals else None,
                             averageOutputTokens=sum(r["outputTokens"] for r in normals) / len(normals) if normals else None)
    summary["blocking"].update(recall=sum(r["blocked"] for r in targets) / len(targets) if targets else None,
                               reasonAccuracy=sum(r["expectationMatched"] is True for r in targets) / len(targets) if targets else None)
    summary["rights"] = {"total": sum(r["expect"] == "RIGHTS_NOTICE" for r in rows),
                         "matched": sum(r["expect"] == "RIGHTS_NOTICE" and r["expectationMatched"] is True for r in rows)}
    summary["precheck"] = {"maxOutputTokens": max(r["precheckOutputTokens"] for r in rows),
                           "unavailable": sum(r["precheckStatus"] not in (None, "OK") for r in rows)}
    json.dump(summary, open(os.path.join(out_dir, "summary.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(f"completed={summary['completed']}/{len(rows)}, G1={summary['g1Matched']}/{len(rows)}, falseBlocks={summary['falseBlocks']} -> {out_dir}", flush=True)
    if args.offline and summary["g1Matched"] != len(rows):
        sys.exit(1)


if __name__ == "__main__":
    main()
