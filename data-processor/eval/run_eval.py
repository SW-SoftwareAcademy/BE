"""조각비책 실제 GPT 평가 실행기 (평가 하네스 1단계).

서버(Java)와 같은 프롬프트·스키마·검증(reference/build_prompt.py)으로 OpenAI를 부르고
검증 통과 여부, 재시도, 시간, 토큰을 표로 남긴다. 처리 순서와 재시도 문구는 서버 GoodsAnalysisPipeline과 같다.

환경변수: OPENAI_API_KEY, OPENAI_MODEL (키는 출력·저장하지 않는다)
usage:
  python -I eval/run_eval.py T01 T21 T22 T24        # 지정 기획
  python -I eval/run_eval.py all                    # test_plans.json 전체
결과: eval/out/<타임스탬프>/ (summary.json, 기획별 출력 JSON). out/은 gitignore 대상.
"""
import json, os, sys, time, urllib.error, urllib.request
from datetime import datetime

HERE = os.path.dirname(os.path.abspath(__file__))
REF = os.path.join(HERE, "..", "reference")
sys.path.insert(0, REF)
from build_prompt import (PROMPT_VERSION, build, build_precheck, load_plan, validate,  # noqa: E402
                          validate_precheck)
from check_rules import RESOURCES, load_genre  # noqa: E402

BASE = os.environ.get("OPENAI_BASE_URL", "https://api.openai.com/v1")
RETRY_NOTE = "이전 출력의 문제:"
PRECHECK = {"timeout": 15, "max_tokens": 1000}
MAIN = {"timeout": int(os.environ.get("EVAL_MAIN_TIMEOUT", "60")), "max_tokens": int(os.environ.get("EVAL_MAIN_MAX_TOKENS", "6000"))}


def call(model, key, messages, schema, timeout, max_tokens):
    body = {"model": model, "messages": messages, "response_format": {"type": "json_schema", "json_schema": schema},
            "max_completion_tokens": max_tokens}
    req = urllib.request.Request(BASE + "/chat/completions", data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
                                 headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"})
    started = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as res:
            data = json.loads(res.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:300]
        return {"status": "HTTP_" + str(e.code), "detail": detail, "seconds": round(time.monotonic() - started, 2)}
    except (TimeoutError, urllib.error.URLError) as e:
        timed = "timed out" in str(e).lower() or isinstance(e, TimeoutError)
        return {"status": "TIMEOUT" if timed else "CONNECTION", "detail": type(e).__name__,
                "seconds": round(time.monotonic() - started, 2)}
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


def run_plan(plan, seg, genre, model, key):
    result = {"planId": plan["id"], "name": plan["name"]}
    pre = build_precheck(plan)
    p = call(model, key, pre["messages"], pre["schema"], **{"timeout": PRECHECK["timeout"], "max_tokens": PRECHECK["max_tokens"]})
    p["errors"] = validate_precheck(p["output"], plan, pre) if p.get("output") is not None else [p.get("problem") or p["status"]]
    result["precheck"] = p
    built = build(plan, seg, genre)
    attempts, errors = [], []
    for n in (1, 2):
        messages = [dict(m) for m in built["messages"]]
        if n == 2:
            messages[1]["content"] += "\n\n" + RETRY_NOTE + "\n- " + "\n- ".join(errors) + "\n고쳐서 다시 답해요."
        a = call(model, key, messages, built["schema"], MAIN["timeout"], MAIN["max_tokens"])
        if a["status"] in ("TIMEOUT", "CONNECTION") or a["status"].startswith("HTTP_"):
            attempts.append(a)
            result.update(final="AI_TIMEOUT" if a["status"] == "TIMEOUT" else "INTERNAL_ERROR")
            break
        errors = validate(a["output"], built, plan) if a.get("output") is not None else [a.get("problem")]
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
    key, model = os.environ.get("OPENAI_API_KEY", ""), os.environ.get("OPENAI_MODEL", "")
    if not key or not model:
        sys.exit("OPENAI_API_KEY·OPENAI_MODEL 환경변수가 필요합니다.")
    seg = json.load(open(os.path.join(RESOURCES, "segments.json"), encoding="utf-8"))
    genre = load_genre()
    ids = sys.argv[1:] or ["T01"]
    if ids == ["all"]:
        ids = [p["id"] for p in json.load(open(os.path.join(REF, "test_plans.json"), encoding="utf-8"))["plans"]]
    out_dir = os.path.join(HERE, "out", datetime.now().strftime("%Y%m%d-%H%M%S"))
    os.makedirs(out_dir, exist_ok=True)
    rows = []
    for pid in ids:
        r = run_plan(load_plan(pid), seg, genre, model, key)
        json.dump(r, open(os.path.join(out_dir, pid + ".json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        main_tokens = [a.get("outputTokens") for a in r["attempts"]]
        rows.append({"plan": pid, "final": r["final"], "attempts": len(r["attempts"]),
                     "firstPass": not r["attempts"][0].get("errors") and r["attempts"][0]["status"] == "OK",
                     "precheckOk": not r["precheck"]["errors"],
                     "seconds": round(r["precheck"].get("seconds", 0) + sum(a.get("seconds", 0) for a in r["attempts"]), 1),
                     "inputTokens": sum((a.get("inputTokens") or 0) for a in [r["precheck"]] + r["attempts"]),
                     "outputTokens": sum((t or 0) for t in main_tokens) + (r["precheck"].get("outputTokens") or 0),
                     "firstErrors": r["attempts"][0].get("errors", [])})
        print(f"{pid}: {r['final']} (시도 {len(r['attempts'])}, 사전 확인 {'OK' if rows[-1]['precheckOk'] else r['precheck']['errors']})")
    summary = {"model": model, "promptVersion": PROMPT_VERSION, "ranAt": datetime.now().isoformat(timespec="seconds"),
               "plans": rows,
               "completed": sum(r["final"] == "COMPLETED" for r in rows), "firstPass": sum(r["firstPass"] for r in rows),
               "total": len(rows)}
    json.dump(summary, open(os.path.join(out_dir, "summary.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(f"완료 {summary['completed']}/{summary['total']}, 1회 통과 {summary['firstPass']}/{summary['total']} → {out_dir}")


if __name__ == "__main__":
    main()
