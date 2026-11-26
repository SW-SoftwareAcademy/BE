"""조각비책 점검 규칙 시험 구현 (참고용, 서버 구현은 Java로 따로).

기획서 값과 segments.json(+ genre_segments.json)을 비교해 걸리는 점검 항목(hits)을 만든다.
AI에는 이 hits만 근거로 넘기고, AI는 hint 방향으로 문장을 쓴다.
근거 id는 {나라}-{규칙}-{지표}로 한 요청 안에서 겹치지 않는다(A18 result.evidence[].id와 같은 형식).
R14~R17(작품 장르·의류 요인)은 2026-11-26 추가. genre_segments.json이 없으면 건너뛴다.
usage: python -I check_rules.py <segments.json> <out.txt> [genre_segments.json]
  (data-processor/reference 안에서 실행. 기본 데이터 위치는 src/main/resources/jogakbichaek, 환경변수 JOGAKBICHAEK_RESOURCES로 바꿀 수 있음)
"""
import json, math, os, sys

# 기준값: 초안. 테스트 입력으로 돌려 보고 조정한다.
CHAR_DIFF = 5.0      # R1 타깃 나이대 캐릭터 경험률이 전체보다 이만큼(%p) 낮거나 높으면
INTENT_LOW, INTENT_HIGH = 30.0, 60.0      # R2 품목 구매 의향
UNKNOWN_LOW, UNKNOWN_HIGH = 30.0, 45.0    # R4 낯선 브랜드 구매 의향
TRAD_LOW, TRAD_HIGH = 30.0, 60.0          # R5 전통문화 체험 의향
MEDIA_HIGH = 25.0    # R6 구매 이유 '영화·방송에 등장'
INFL_LOW, INFL_HIGH = 50.0, 75.0          # R7 한류의 제품 구매 영향
GENDER_DIFF = 10.0   # R8 남녀 구매 의향 차이
SMALL_N = 100        # R9 표본 경고
SPEND_HIGH, SPEND_LOW = 1.0, 0.3  # R12 판매가 ÷ 그 나라 한국 패션 월평균 지출
DEV_MIN = 3.0        # R13 타깃 집단이 그 나라 전체와 이만큼(%p) 이상 다른 지표만
DEV_TOP = 2          # R13 나라마다 최대 개수
USD_KRW = 1400       # 시험용 가정 환율. 실제 구현은 환율 API나 설정값으로 바꾼다
GENRE_ABS_LOW = 30.0  # R14 타깃 집단의 장르 경험률이 이보다 낮으면 주의
GENRE_DIFF = 5.0      # R14 타깃 집단이 나라 전체보다 이만큼(%p) 낮거나 높으면
DEV_METRICS = ["intent.overall", "intent.unknownBrand", "intent.accessory", "intent.apparel",
               "intent.traditionalCulture", "hallyuInfluence", "reason.price", "reason.quality",
               "reason.brandTrend", "reason.mediaAppearance", "reason.wordOfMouth"]

# 나라 성향(country): 기획서와 상관없이 그 나라에서 거의 늘 같은 결과가 나오는 규칙 → 나라당 한 번, 배경으로만
# 기획서 반응(plan): 기획서 값(품목·나이대·성별·소재·가격)에 따라 달라지는 규칙 → 조언에서 먼저 다룬다
SCOPE = {"R0": "country", "R3": "country", "R4": "country", "R6": "country", "R7": "country", "R9": "country",
         "R1": "plan", "R2": "plan", "R5": "plan", "R8": "plan", "R10": "plan", "R12": "plan", "R13": "plan",
         "R14": "plan", "R15": "plan", "R16": "plan", "R17": "plan"}

# 작품 장르 칩 → 조사 장르. 묶음 칩은 경험률이 높은 쪽 장르를 쓴다.
# ORIGINAL_CHARACTER는 R1(캐릭터 경험률)이 맡고, TRADITIONAL은 R5가 맡는다. K_LIFESTYLE·OTHER는 연결 없음.
GENRE_MAP = {"KPOP": ["music"], "DRAMA_FILM": ["drama", "film"], "WEBTOON_ANIMATION": ["webtoon", "animation"],
             "GAME": ["game"]}

# 좋아하는 이유(호감요인) → 굿즈에서 살릴 방향. 위에서부터 처음 맞는 것을 쓴다. None이면 굿즈 조언에 쓰지 않는다.
APPEAL_HINT = [
    (("배우", "스타가"), None),  # 실존 배우·한류 스타 관련이라 굿즈 조언에 쓰지 않음(권리 문제). '스타일'은 걸리지 않게 '스타가'로 찾는다
    (("연애",), "로맨스 장면과 감정을 담기"),
    (("원작",), "작품 세계관과 이야기를 함께 소개"),
    (("재미있는",), "놀이·게임 같은 재미 요소를 담기"),
    (("스토리",), "장면·대사·이야기를 굿즈에 담기"),
    (("퍼포먼스",), "무대·포즈·동작을 모티브로"),
    (("음악",), "곡과 가사의 분위기를 디자인으로"),
    (("인간적인",), "캐릭터·작가의 인간적인 이야기를 곁들이기"),
    (("외모나 스타일",), "의상·스타일 감각을 디자인에 담기"),
    (("생김새",), "캐릭터 생김새가 잘 보이게 크게 쓰기"),
    (("캐릭터",), "캐릭터 성격이 드러나는 표정·포즈"),
    (("제품 종류",), "옵션과 종류를 다양하게"),
    (("영상미", "그래픽", "그림"), "그림체와 색감을 살리기"),
    (("게임 플레이",), "게임 요소(아이템·도트)를 모티브로"),
    (("한국 생활",), "한국 일상 요소를 곁들이기"),
    (("소재 또는 장르",), "작품만의 독특한 소재를 앞세우기"),
    (("컨셉", "포맷"), "콘셉트가 한눈에 보이게"),
    (("사실적",), "사실적인 묘사를 살리기"),
    (("디자인", "스타일"), "디자인과 스타일을 앞세우기"),
    (("품질 대비 가격", "가격이 적당", "가격이 저렴"), "가격 대비 구성을 강조"),
    (("품질",), "소재·마감을 상세 사진으로"),
    (("가격",), "가격 대비 구성을 강조"),
]

# 꺼리는 이유(호감 저해요인) → (레벨, 굿즈 조언). 위에서부터 처음 맞는 것을 쓴다. 맞는 게 없으면 굿즈와 관계없어 건너뜀.
BARRIER_HINT = [
    (("역사",), "주의", "역사·국가 상징 소재는 피하거나 조심하기"),
    (("주위 반응",), "정보", "일상에서 부담 없이 쓸 수 있는 디자인 옵션도 함께"),
    (("다양한 문화",), "정보", "현지 문화에 거슬리는 표현이 없는지 점검"),
    (("한국어", "가사", "번역", "자막", "언어"), "정보", "한글 문구가 있으면 현지어를 같이 쓰고, 판매 문구는 현지어를 먼저"),
    (("한국적 요소",), "정보", "한국 색은 디자인 포인트로만"),
    (("진부", "획일"), "정보", "흔한 모티브 대신 작품 고유 요소를 앞세우기"),
    (("상업적", "지나친 소비"), "정보", "랜덤 구성이나 여러 번 사게 만드는 구성은 피하기"),
    (("자극적",), "정보", "자극적인 표현은 피하기"),
    (("가격이 비싸",), "정보", "기본형·소형 옵션으로 가격 부담 줄이기"),
    (("구매하기 어려",), "정보", "배송·결제 방법 안내를 앞에"),
    (("품질이 떨어",), "정보", "소재·마감을 상세 사진으로"),
    (("사이즈",), "정보", "사이즈 옵션 늘리기"),
]

_HERE = os.path.dirname(os.path.abspath(__file__))
# 참조 데이터는 Spring 리소스 폴더의 것을 읽는다(data-processor/reference → ../../src/main/resources/jogakbichaek)
RESOURCES = os.environ.get("JOGAKBICHAEK_RESOURCES") or os.path.normpath(
    os.path.join(_HERE, "..", "..", "src", "main", "resources", "jogakbichaek"))
_GENRE = {}


def load_genre(path=None):
    path = path or os.path.join(RESOURCES, "genre_segments.json")
    return json.load(open(path, encoding="utf-8")) if os.path.exists(path) else None


def obj(word):
    """목적격 조사: 받침이 있으면 '을', 없으면 '를'."""
    last = word[-1]
    has_final = "가" <= last <= "힣" and (ord(last) - 0xAC00) % 28 != 0
    return word + ("을" if has_final else "를")


def _match(rules, label):
    for keys, *rest in rules:
        if any(k in label for k in keys):
            return rest
    return None

REASON_HINT = {
    "reason.price": "가격 대비 구성(세트, 실용 기능)을 강조",
    "reason.quality": "소재·마감·내구성을 상세 사진으로 보여주기",
    "reason.brandTrend": "작가와 작품 이야기, SNS 화제성을 앞세우기",
    "reason.usability": "실제 쓰임새를 보여주기",
    "reason.purchaseConvenience": "구매·배송이 쉽다는 점을 안내",
    "reason.wordOfMouth": "후기와 추천을 모으기",
    "reason.countryImage": "한국 작품이라는 점을 강조",
    "reason.mediaAppearance": "영상·웹툰으로 캐릭터를 먼저 노출",
}
SEG_KO = {"total": "전체", "male": "남성", "female": "여성", "age10s": "10대", "age20s": "20대",
          "age30s": "30대", "age40s": "40대", "age50s": "50대"}


def seg_value(c, metric, ages=None, gender=None):
    """타깃 나이대가 있으면 표본 수로 가중 평균, 없으면 성별, 둘 다 없으면 전체."""
    vals = c["metrics"][metric]["values"]
    n = c["reasonSampleSize"] if metric.startswith("reason.") else c["sampleSize"]
    if ages:
        tot = sum(n[a] for a in ages)
        return round(sum(vals[a] * n[a] for a in ages) / tot, 1), "·".join(SEG_KO[a] for a in ages)
    if gender:
        return vals[gender], SEG_KO[gender]
    return vals["total"], "전체"


def genre_value(gc, g, ages=None, gender=None):
    """genre_segments.json의 장르 경험률. 값 고르기는 seg_value와 같다."""
    vals, n = gc["experience"][g], gc["sampleSize"]
    if ages:
        tot = sum(n[a] for a in ages)
        return round(sum(vals[a] * n[a] for a in ages) / tot, 1), "·".join(SEG_KO[a] for a in ages)
    if gender:
        return vals[gender], SEG_KO[gender]
    return vals["total"], "전체"


def evaluate(seg, plan, genre=None):
    if genre is None:
        if "default" not in _GENRE:
            _GENRE["default"] = load_genre()
        genre = _GENRE["default"]
    gko = genre["genres"] if genre else {}
    out = {}
    for code in plan["countries"]:
        c = seg["countries"].get(code)
        if c is None:
            out[code] = [{"rule": "R0", "level": "자료 없음", "hint": "이 나라는 나라별 자료가 없어 점검하지 않음"}]
            continue
        ages, gender, cat = plan.get("targetAges"), plan.get("targetGender"), plan.get("goodsCategory")
        hits = []
        if ages:  # 조사 대상(만 15~59세) 밖 나이대는 빼고, 남는 게 없으면 전체 열로 계산
            known = [a for a in ages if a in c["sampleSize"] and a.startswith("age")]
            dropped = [a for a in ages if a not in known]
            if dropped:
                hits.append({"id": f"{code}-R0-age", "rule": "R0", "level": "참고", "evidence": None,
                             "hint": f"{', '.join(dropped)}는 조사 대상(만 15~59세) 밖이라 " + ("나머지 나이대로만 판단" if known else "타깃 나이대 없이 전체 값으로 판단")})
            ages = known or None

        def hit(rule, level, hint, metric, value, label, compare=None):
            m = c["metrics"][metric]
            hits.append({"id": f"{code}-{rule}-{metric}", "rule": rule, "level": level, "hint": hint,
                         "evidence": {"metric": m["label"], "segment": label, "value": value, "unit": m["unit"],
                                      "compare": compare, "page": m["page"]}})

        seen_hints = set()

        def ghit(rule, level, hint, key, metric_label, segment, value, compare, page):
            """장르 자료(genre_segments.json) 근거 항목. 같은 나라에서 같은 조언은 한 번만."""
            if rule in ("R15", "R16", "R17") and hint.split(" → ")[-1] in seen_hints:
                return
            seen_hints.add(hint.split(" → ")[-1])
            hits.append({"id": f"{code}-{rule}-{key}", "rule": rule, "level": level, "hint": hint,
                         "evidence": {"metric": metric_label, "segment": segment, "value": value, "unit": "%",
                                      "compare": compare, "page": page}})

        chips = plan.get("contentGenres") or []
        genre_only = any(g in GENRE_MAP for g in chips) and "ORIGINAL_CHARACTER" not in chips
        if ages and not genre_only and (plan.get("surveyGenres") is None or "ORIGINAL_CHARACTER" in chips):  # R1. K-pop·드라마·웹툰·게임만 고르면 R14(장르 경험률)가 대신한다(2026-11-26)
            v, lb = seg_value(c, "characterExperience", ages)
            t = c["metrics"]["characterExperience"]["values"]["total"]
            if v <= t - CHAR_DIFF:
                hit("R1", "주의", "타깃 나이대는 한국 캐릭터 경험이 적음 → 타깃 재검토, 또는 캐릭터보다 디자인·쓰임새로 소개", "characterExperience", v, lb, {"전체": t})
            elif v >= t + CHAR_DIFF:
                hit("R1", "좋음", "타깃 나이대가 한국 캐릭터를 많이 경험함 → 캐릭터를 전면에", "characterExperience", v, lb, {"전체": t})
        if cat in ("accessory", "apparel"):  # R2
            metric = f"intent.{cat}"
            v, lb = seg_value(c, metric, ages, gender)
            if v < INTENT_LOW:
                hit("R2", "주의", "이 품목 구매 의향이 낮음 → 소량·예약 판매로 수요 먼저 확인", metric, v, lb)
            elif v >= INTENT_HIGH:
                hit("R2", "좋음", "이 품목 구매 의향이 높음 → 구성·옵션을 늘려 볼 만함", metric, v, lb)
        reasons = sorted(((seg_value(c, r, ages, gender)[0], r) for r in REASON_HINT), reverse=True)[:2]  # R3
        lb = seg_value(c, "reason.price", ages, gender)[1]
        for rank, (v, r) in enumerate(reasons, 1):
            hit("R3", "정보", f"구매 이유 {rank}위 → {REASON_HINT[r]}", r, v, lb)
        v, lb = seg_value(c, "intent.unknownBrand", ages, gender)  # R4
        if v < UNKNOWN_LOW:
            hit("R4", "주의", "처음 보는 작가 제품은 잘 사지 않음 → 작가 소개·제작 과정·후기를 먼저", "intent.unknownBrand", v, lb)
        elif v >= UNKNOWN_HIGH:
            hit("R4", "좋음", "처음 보는 작가 제품도 시도해 볼 여지가 큼", "intent.unknownBrand", v, lb)
        if "traditional" in plan.get("motifTags", []) or "TRADITIONAL" in (plan.get("contentGenres") or []):  # R5
            v, lb = seg_value(c, "intent.traditionalCulture", ages, gender)
            if v < TRAD_LOW:
                hit("R5", "주의", "전통문화 관심이 낮음 → 전통 요소는 디자인 포인트로만", "intent.traditionalCulture", v, lb)
            elif v >= TRAD_HIGH:
                hit("R5", "좋음", "전통문화 관심이 높음 → 한국 이야기·전통 요소를 앞세우기", "intent.traditionalCulture", v, lb)
            else:
                hit("R5", "정보", "전통문화 관심이 보통 → 전통 요소에 짧은 설명을 곁들이기", "intent.traditionalCulture", v, lb)
        v, lb = seg_value(c, "reason.mediaAppearance", ages, gender)  # R6
        if v >= MEDIA_HIGH:
            hit("R6", "정보", "영상·방송 노출이 구매로 이어지는 편 → 짧은 영상·웹툰으로 캐릭터를 먼저 보여주기", "reason.mediaAppearance", v, lb)
        v, lb = seg_value(c, "hallyuInfluence", ages, gender)  # R7
        if v < INFL_LOW:
            hit("R7", "정보", "한국 콘텐츠가 구매로 덜 이어짐 → 한국 굿즈라는 점보다 디자인·쓰임새를 앞세우기", "hallyuInfluence", v, lb)
        elif v >= INFL_HIGH:
            hit("R7", "좋음", "한국 콘텐츠가 구매로 잘 이어짐 → 한국 작가 작품이라는 점을 전면에", "hallyuInfluence", v, lb)
        if gender and cat in ("accessory", "apparel"):  # R8
            metric = f"intent.{cat}"
            vals = c["metrics"][metric]["values"]
            other = "female" if gender == "male" else "male"
            d = round(vals[gender] - vals[other], 1)
            if d >= GENDER_DIFF:
                hit("R8", "좋음", "타깃 성별의 구매 의향이 더 높음", metric, vals[gender], SEG_KO[gender], {SEG_KO[other]: vals[other]})
            elif d <= -GENDER_DIFF:
                hit("R8", "주의", "반대 성별의 구매 의향이 더 높음 → 타깃 확장 검토", metric, vals[gender], SEG_KO[gender], {SEG_KO[other]: vals[other]})
        if cat in ("accessory", "apparel"):  # R12 가격 부담 (패션 지출을 가장 가까운 기준으로 씀)
            ctx = c["context"]
            usd = round(plan["salePrice"] / USD_KRW, 1)
            spend = ctx["monthlySpendUsd"]["fashion"]
            ratio = round(usd / spend, 2)
            ev = {"metric": "한국 패션 월평균 지출(패션 경험자)", "segment": "전체", "value": spend, "unit": "USD/월",
                  "compare": {"판매가(USD, 가정 환율)": usd, "1인당 GDP(USD)": ctx["gdpPerCapitaUsd2024"]},
                  "page": ctx["pages"]["spend"]}
            if ratio >= SPEND_HIGH:
                hits.append({"id": f"{code}-R12-fashionSpend", "rule": "R12", "level": "주의", "ratio": ratio, "evidence": ev,
                             "hint": "한 개 가격이 이 나라 한국 패션 월평균 지출 이상 → 가격을 낮춘 기본형이나 소형 옵션을 함께 제안"})
            elif ratio <= SPEND_LOW:
                hits.append({"id": f"{code}-R12-fashionSpend", "rule": "R12", "level": "좋음", "ratio": ratio, "evidence": ev,
                             "hint": "월평균 지출에 비해 가격 부담이 작음 → 여러 개 묶음 구성도 가능"})
        if ages or gender:  # R13 타깃 집단이 그 나라 평균과 특히 다른 지표
            devs = []
            for mtr in DEV_METRICS:
                if plan.get("surveyGenres") is not None and mtr=="intent.traditionalCulture" and "TRADITIONAL" not in chips:
                    continue
                if mtr in ("intent.accessory", "intent.apparel") and mtr != f"intent.{cat}":
                    continue  # 다른 품목의 구매 의향은 이 기획과 관계없음(2026-11-26)
                v, lb = seg_value(c, mtr, ages, gender)
                t = c["metrics"][mtr]["values"]["total"]
                if abs(v - t) >= DEV_MIN:
                    devs.append((abs(v - t), mtr, v, t, lb))
            for _, mtr, v, t, lb in sorted(devs, reverse=True)[:DEV_TOP]:
                d = round(v - t, 1)
                hit("R13", "정보", f"타깃 집단은 이 지표가 나라 전체보다 {'높음' if d > 0 else '낮음'}({d:+}%p) → 조언에 반영",
                    mtr, v, lb, {"전체": t})
        gc = genre["countries"].get(code) if genre and code in genre.get("targetCountries", [code]) else None
        if gc:
            for cg in plan.get("contentGenres") or []:  # R14 장르 경험률, R15 좋아하는 이유, R16 꺼리는 이유
                sub = GENRE_MAP.get(cg)
                if sub and plan.get("surveyGenres") is not None:
                    sub = [g for g in sub if g in plan["surveyGenres"]]
                if not sub:
                    continue
                v, g = max((genre_value(gc, s, ages, gender)[0], s) for s in sub)  # 묶음 칩은 높은 쪽 장르
                lb = genre_value(gc, g, ages, gender)[1]
                t = gc["experience"][g]["total"]
                label = f"한국 {gko[g]} 경험률"
                page = gc["pages"]["experience"]
                if v < GENRE_ABS_LOW:
                    ghit("R14", "주의", f"이 나라 타깃은 한국 {gko[g]} 경험이 적음 → 장르를 모르는 사람도 알아볼 디자인·설명, 또는 타깃·나라 재검토",
                         g, label, lb, v, {"전체": t} if lb != "전체" else None, page)
                elif lb != "전체" and v <= t - GENRE_DIFF:
                    ghit("R14", "주의", f"타깃 집단은 한국 {gko[g]} 경험이 나라 전체보다 적음 → 타깃 재검토, 또는 장르를 몰라도 통하는 디자인",
                         g, label, lb, v, {"전체": t}, page)
                elif lb != "전체" and v >= t + GENRE_DIFF:
                    ghit("R14", "좋음", f"타깃 집단이 한국 {obj(gko[g])} 많이 경험함 → 장르 요소를 전면에",
                         g, label, lb, v, {"전체": t}, page)
                f = gc["factors"].get(g)
                if not f:
                    continue
                fpage = gc["pages"]["factors"]
                seg_lb = f"{gko[g]} 경험자 전체"
                usable = [(i, a) for i, a in enumerate(f["appeal"], 1) if (_match(APPEAL_HINT, a["label"]) or [None])[0]]
                for i, a in usable[:2]:
                    adv = _match(APPEAL_HINT, a["label"])[0]
                    ghit("R15", "정보", f"{obj(gko[g])} 좋아하는 이유 '{a['label']}' {a['top2']}% → {adv}",
                         f"{g}-appeal{i}", f"한국 {gko[g]} 호감요인(1+2순위)", seg_lb, a["top2"], None, fpage)
                for i, b in enumerate(f["barrier"], 1):
                    m = _match(BARRIER_HINT, b["label"])
                    if not m or ("사이즈" in b["label"] and cat != "apparel"):
                        continue
                    ghit("R16", m[0], f"{obj(gko[g])} 꺼리는 이유 '{b['label']}' {b['top2']}% → {m[1]}",
                         f"{g}-barrier{i}", f"한국 {gko[g]} 호감 저해요인(1+2순위)", seg_lb, b["top2"], None, fpage)
            f = gc["factors"].get("fashion")
            if cat == "apparel" and f:  # R17 의류 품목: 패션 호감·저해요인
                fpage = gc["pages"]["factors"]
                usable = [(i, a) for i, a in enumerate(f["appeal"], 1) if (_match(APPEAL_HINT, a["label"]) or [None])[0]]
                for i, a in usable[:1]:
                    adv = _match(APPEAL_HINT, a["label"])[0]
                    ghit("R17", "정보", f"한국 패션을 좋아하는 이유 '{a['label']}' {a['top2']}% → {adv}",
                         f"fashion-appeal{i}", "한국 패션 호감요인(1+2순위)", "패션 경험자 전체", a["top2"], None, fpage)
                mapped = [(i, b, _match(BARRIER_HINT, b["label"])) for i, b in enumerate(f["barrier"], 1)]
                for i, b, m in [x for x in mapped if x[2]][:2]:  # 꺼리는 이유는 앞의 2개까지
                    if m:
                        ghit("R17", m[0], f"한국 패션을 꺼리는 이유 '{b['label']}' {b['top2']}% → {m[1]}",
                             f"fashion-barrier{i}", "한국 패션 호감 저해요인(1+2순위)", "패션 경험자 전체", b["top2"], None, fpage)
        if ages and any(c["sampleSize"][a] < SMALL_N for a in ages):  # R9
            small = [SEG_KO[a] for a in ages if c["sampleSize"][a] < SMALL_N]
            hits.append({"id": f"{code}-R9-sample", "rule": "R9", "level": "참고",
                         "hint": f"{'·'.join(small)} 표본이 {SMALL_N}명 미만이라 이 나라 수치는 참고용으로만 말하기", "evidence": None})
        for h in hits:
            h["scope"] = SCOPE.get(h["rule"], "plan")
        out[code] = hits
    p, u, mold, q = plan["salePrice"], plan["unitCost"], plan["moldCost"], plan["minQuantity"]  # R10
    if p <= u:
        r10 = {"rule": "R10", "level": "주의", "hint": "판매가가 원가보다 낮거나 같음"}
    else:
        be = math.ceil(mold / (p - u))
        r10 = {"rule": "R10", "level": "좋음" if be <= q else "주의", "breakEven": be,
               "hint": f"손익분기 {be}개 ≤ 최소 수량 {q}개 → 넉넉함" if be <= q else f"손익분기 {be}개 > 최소 수량 {q}개 → 판 제작비나 가격 조정"}
    return out, r10


PLANS = [
    {"name": "기획서 A: 달토끼 아크릴 키링", "countries": ["JP", "US", "PH"], "goodsCategory": "accessory",
     "targetAges": ["age10s", "age20s"], "motifTags": ["animal", "folktale"], "contentGenres": ["ORIGINAL_CHARACTER", "TRADITIONAL"],
     "salePrice": 12000, "unitCost": 5000, "moldCost": 150000, "minQuantity": 30},
    {"name": "기획서 B: 민화 호랑이 티셔츠", "countries": ["JP", "US", "PH"], "goodsCategory": "apparel",
     "targetAges": ["age30s", "age40s"], "motifTags": ["traditional", "animal"], "contentGenres": ["TRADITIONAL"],
     "salePrice": 35000, "unitCost": 14000, "moldCost": 200000, "minQuantity": 30},
]

if __name__ == "__main__":
    seg = json.load(open(sys.argv[1], encoding="utf-8"))
    genre = load_genre(sys.argv[3] if len(sys.argv) > 3 else None)
    names = {k: v["countryNameKo"] for k, v in seg["countries"].items()}
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        for plan in PLANS:
            res, r10 = evaluate(seg, plan, genre)
            f.write(f"### {plan['name']}\n")
            for code, hits in res.items():
                f.write(f"[{names.get(code, code)}]\n")
                for h in hits:
                    e = h.get("evidence")
                    unit = ("%" if e.get("unit", "%") == "%" else " " + e["unit"]) if e else ""
                    ev = f" ({e['metric']} · {e['segment']} {e['value']}{unit}" +(f", 비교 {e['compare']}" if e['compare'] else "") + f" · {e['page']})" if e else ""
                    f.write(f"  {h['rule']} {h['level']}: {h['hint']}{ev}\n")
            f.write(f"[공통] R10 {r10['level']}: {r10['hint']}\n\n")
