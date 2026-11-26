"""나이대·성별별 지표(segments.json)를 만든다.

값은 2026 해외한류실태조사 분석편 국가별 장의 표를 페이지 이미지로 보고 옮긴 것이다(2026-11-14~16, 미국은 2026-11-26).
열 순서: 전체, 남성, 여성, 10대, 20대, 30대, 40대, 50대
대상 나라는 일본·미국·필리핀이다(2026-11-26 사용자 정정). 중국은 11-16에 잘못된 기준으로 옮긴 값이라 대상이 아니지만 지우지 않고 둔다.
usage: python -I build_segments.py <out.json>
"""
import json, sys

SEG = ["total", "male", "female", "age10s", "age20s", "age30s", "age40s", "age50s"]
SEG_KO = {"total": "전체", "male": "남성", "female": "여성", "age10s": "10대", "age20s": "20대",
          "age30s": "30대", "age40s": "40대", "age50s": "50대"}

METRIC_INFO = {
    "characterExperience": ("한국 캐릭터 경험률", "전체 응답자"),
    "accessoryPurchased": ("최근 1년 한국산 액세서리 구매율", "전체 응답자"),
    "apparelPurchased": ("최근 1년 한국산 의류 구매율", "전체 응답자"),
    "reason.price": ("한국 제품 구매 이유: 가격", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.quality": ("한국 제품 구매 이유: 품질", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.usability": ("한국 제품 구매 이유: 사용 편리성", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.purchaseConvenience": ("한국 제품 구매 이유: 구매 편리성", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.brandTrend": ("한국 제품 구매 이유: 브랜드 인지도/유행", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.wordOfMouth": ("한국 제품 구매 이유: 주위 평판", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.countryImage": ("한국 제품 구매 이유: 국가 이미지", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "reason.mediaAppearance": ("한국 제품 구매 이유: 영화·방송에 등장", "한국 제품 구매 경험자, 최대 3개 중복응답"),
    "intent.overall": ("전반적인 한국 제품 구매 의향", "전체 응답자, 의향 있음(4+5)"),
    "intent.unknownBrand": ("잘 모르는 브랜드라도 한국 제품 구매 의향", "전체 응답자, 의향 있음(4+5)"),
    "intent.accessory": ("한국산 액세서리 구매 의향", "전체 응답자, 의향 있음(4+5)"),
    "intent.apparel": ("한국산 의류 구매 의향", "전체 응답자, 의향 있음(4+5)"),
    "intent.traditionalCulture": ("한국 전통문화 체험 의향", "전체 응답자, 의향 있음(4+5)"),
    "hallyuInfluence": ("한국 콘텐츠가 한국 제품 구매에 영향을 준다(4+5)", "전체 응답자"),
}

DATA = {
    "JP": {
        "countryNameKo": "일본",
        "base": [1000, 500, 500, 251, 251, 251, 124, 123],
        "reasonBase": [907, 439, 468, 227, 225, 230, 111, 114],
        "pages": {"characterExperience": "78쪽 표 2-2-1", "purchased": "121쪽 표 2-2-31", "reason": "122쪽 표 2-2-32",
                  "intent": "124쪽 표 2-2-33", "hallyuInfluence": "125쪽 표 2-2-34"},
        "m": {
            "characterExperience": [25.4, 24.5, 26.3, 32.3, 32.2, 19.9, 19.0, 15.5],
            "accessoryPurchased": [44.0, 43.0, 45.0, 51.4, 50.6, 42.2, 30.7, 32.5],
            "apparelPurchased": [49.9, 45.9, 53.9, 58.2, 55.3, 50.2, 36.8, 34.7],
            "reason.price": [55.1, 51.5, 58.4, 52.0, 51.9, 56.6, 62.2, 57.4],
            "reason.quality": [45.8, 50.2, 41.7, 42.7, 40.0, 56.0, 51.4, 37.5],
            "reason.usability": [39.9, 38.8, 41.0, 38.3, 40.0, 37.7, 51.4, 36.0],
            "reason.purchaseConvenience": [32.1, 32.4, 31.9, 33.0, 34.6, 34.8, 25.5, 26.5],
            "reason.brandTrend": [22.7, 22.8, 22.5, 27.8, 23.2, 20.8, 19.4, 18.3],
            "reason.wordOfMouth": [21.0, 20.3, 21.6, 26.0, 25.0, 17.9, 12.5, 17.7],
            "reason.countryImage": [13.1, 16.4, 10.0, 10.6, 17.4, 13.4, 10.7, 11.4],
            "reason.mediaAppearance": [10.9, 10.7, 11.1, 10.6, 12.0, 9.1, 10.8, 13.2],
            "intent.overall": [25.8, 25.0, 26.7, 33.1, 29.1, 24.3, 15.8, 17.8],
            "intent.unknownBrand": [14.5, 14.9, 14.2, 17.9, 16.8, 11.9, 11.6, 11.4],
            "intent.accessory": [24.2, 19.2, 29.2, 32.7, 26.7, 21.1, 16.0, 16.3],
            "intent.apparel": [27.8, 22.6, 33.0, 37.8, 28.2, 25.9, 19.3, 18.7],
            "intent.traditionalCulture": [18.5, 20.0, 16.9, 21.1, 21.5, 16.3, 13.6, 16.4],
            "hallyuInfluence": [41.9, 39.6, 44.1, 47.4, 45.1, 39.8, 38.3, 31.7],
        },
    },
    "US": {
        "countryNameKo": "미국",
        "base": [1300, 650, 650, 325, 325, 325, 163, 162],
        "reasonBase": [1255, 629, 626, 313, 315, 314, 157, 156],
        "pages": {"characterExperience": "700쪽 표 3-1-1", "purchased": "743쪽 표 3-1-31", "reason": "744쪽 표 3-1-32",
                  "intent": "746쪽 표 3-1-33", "hallyuInfluence": "747쪽 표 3-1-34"},
        "m": {
            "characterExperience": [48.3, 50.0, 46.7, 56.0, 55.4, 50.5, 32.1, 30.9],
            "accessoryPurchased": [73.8, 78.1, 69.4, 76.6, 79.4, 76.6, 67.7, 57.1],
            "apparelPurchased": [72.1, 76.6, 67.5, 72.6, 79.1, 74.5, 67.0, 57.2],
            "reason.price": [46.4, 44.5, 48.2, 40.3, 44.1, 45.2, 55.2, 56.6],
            "reason.quality": [63.3, 63.2, 63.3, 63.3, 61.6, 63.7, 64.9, 64.1],
            "reason.usability": [36.7, 38.5, 35.0, 33.5, 34.3, 40.4, 35.7, 41.7],
            "reason.purchaseConvenience": [28.6, 29.7, 27.4, 29.1, 30.8, 28.0, 28.1, 24.9],
            "reason.brandTrend": [29.3, 29.2, 29.4, 32.9, 25.4, 31.2, 28.7, 26.8],
            "reason.wordOfMouth": [23.4, 23.0, 23.8, 26.2, 22.5, 23.6, 18.4, 24.3],
            "reason.countryImage": [19.8, 20.9, 18.8, 20.1, 22.9, 17.8, 23.0, 14.1],
            "reason.mediaAppearance": [21.7, 23.0, 20.4, 24.6, 26.3, 21.0, 17.9, 12.0],
            "intent.overall": [65.7, 69.2, 62.2, 66.5, 67.7, 67.7, 65.8, 56.1],
            "intent.unknownBrand": [52.9, 55.9, 50.0, 50.5, 54.2, 58.5, 52.2, 45.1],
            "intent.accessory": [60.2, 58.3, 62.0, 62.8, 61.2, 66.5, 56.5, 43.7],
            "intent.apparel": [59.9, 59.2, 60.6, 61.5, 60.3, 65.0, 58.3, 47.5],
            "intent.traditionalCulture": [63.1, 64.5, 61.7, 67.7, 64.9, 65.0, 57.7, 51.9],
            "hallyuInfluence": [65.0, 65.6, 64.5, 64.3, 68.9, 70.8, 60.9, 51.2],
        },
    },
    "PH": {
        "countryNameKo": "필리핀",
        "base": [700, 350, 350, 176, 176, 176, 87, 85],
        "reasonBase": [698, 349, 349, 176, 176, 175, 86, 85],
        "pages": {"characterExperience": "534쪽 표 2-10-1", "purchased": "576쪽 표 2-10-30", "reason": "577쪽 표 2-10-31",
                  "intent": "579쪽 표 2-10-32", "hallyuInfluence": "580쪽 표 2-10-33"},
        "m": {
            "characterExperience": [69.4, 69.4, 69.3, 71.6, 66.5, 68.8, 71.3, 69.7],
            "accessoryPurchased": [89.7, 86.9, 92.6, 89.8, 90.9, 89.8, 87.2, 89.5],
            "apparelPurchased": [91.6, 89.5, 93.7, 92.1, 93.7, 91.0, 88.4, 90.7],
            "reason.price": [38.4, 44.7, 32.0, 31.3, 35.8, 43.3, 43.5, 42.9],
            "reason.quality": [72.4, 68.6, 76.1, 71.6, 67.6, 75.0, 78.9, 71.8],
            "reason.usability": [29.6, 30.4, 28.7, 33.6, 30.1, 27.4, 25.4, 28.9],
            "reason.purchaseConvenience": [30.0, 29.8, 30.2, 28.9, 31.7, 30.2, 24.3, 34.1],
            "reason.brandTrend": [42.2, 42.5, 42.0, 45.4, 43.2, 42.3, 38.3, 37.6],
            "reason.wordOfMouth": [20.2, 23.6, 16.7, 21.5, 18.2, 20.4, 24.5, 16.7],
            "reason.countryImage": [22.1, 21.1, 23.1, 21.6, 24.5, 20.6, 22.1, 20.9],
            "reason.mediaAppearance": [29.5, 25.1, 33.8, 30.7, 31.8, 31.0, 22.0, 26.5],
            "intent.overall": [74.3, 72.7, 75.9, 72.3, 74.3, 80.6, 66.8, 72.9],
            "intent.unknownBrand": [49.0, 52.1, 46.0, 41.4, 50.1, 55.5, 45.1, 53.1],
            "intent.accessory": [71.2, 66.0, 76.4, 72.3, 71.0, 73.9, 68.9, 66.3],
            "intent.apparel": [76.6, 74.7, 78.4, 79.1, 80.7, 77.2, 64.4, 74.2],
            "intent.traditionalCulture": [75.6, 74.0, 77.3, 71.7, 80.1, 80.0, 72.4, 68.8],
            "hallyuInfluence": [80.2, 78.8, 81.6, 83.7, 84.0, 82.4, 73.4, 67.5],
        },
    },
    "CN": {
        "countryNameKo": "중국",
        "base": [2100, 1050, 1050, 526, 526, 526, 261, 261],
        "reasonBase": [2056, 1026, 1030, 518, 518, 517, 255, 248],
        "pages": {"characterExperience": "20쪽 표 2-1-1", "purchased": "63쪽 표 2-1-31", "reason": "64쪽 표 2-1-32",
                  "intent": "66쪽 표 2-1-33", "hallyuInfluence": "67쪽 표 2-1-34"},
        "m": {
            "characterExperience": [36.3, 36.5, 36.1, 41.3, 43.5, 36.7, 32.3, 14.9],
            "accessoryPurchased": [80.2, 78.7, 81.7, 76.8, 85.6, 82.7, 78.1, 73.2],
            "apparelPurchased": [81.0, 79.3, 82.7, 77.8, 85.0, 84.0, 78.1, 76.3],
            "reason.price": [33.5, 34.9, 32.1, 28.0, 33.0, 36.6, 30.7, 42.3],
            "reason.quality": [49.5, 44.7, 54.3, 47.3, 43.2, 53.2, 58.8, 50.1],
            "reason.usability": [29.7, 30.1, 29.2, 29.3, 27.0, 32.9, 28.6, 30.2],
            "reason.purchaseConvenience": [25.2, 25.6, 24.9, 21.6, 29.5, 25.9, 22.4, 25.4],
            "reason.brandTrend": [46.4, 45.5, 47.3, 51.4, 45.4, 47.6, 47.8, 34.3],
            "reason.wordOfMouth": [30.1, 28.9, 31.2, 29.7, 30.3, 30.4, 30.6, 29.0],
            "reason.countryImage": [19.6, 21.2, 18.0, 20.3, 22.6, 17.8, 16.5, 18.9],
            "reason.mediaAppearance": [22.5, 20.6, 24.5, 26.3, 22.4, 21.3, 23.9, 16.2],
            "intent.overall": [53.5, 52.3, 54.8, 45.2, 54.2, 60.1, 51.7, 57.6],
            "intent.unknownBrand": [35.2, 38.8, 31.6, 29.3, 41.8, 35.6, 31.8, 36.4],
            "intent.accessory": [51.6, 47.8, 55.4, 49.8, 53.0, 55.9, 43.2, 51.8],
            "intent.apparel": [55.2, 52.3, 58.1, 53.0, 59.3, 58.6, 44.7, 54.8],
            "intent.traditionalCulture": [52.0, 53.1, 50.9, 47.3, 51.9, 54.9, 49.8, 57.9],
            "hallyuInfluence": [70.0, 68.7, 71.2, 66.5, 70.2, 78.5, 70.5, 58.7],
        },
    },
}


# 나라 맥락: 1인당 GDP(국가 개황, 자료원 KOTRA 2024)와 한국 문화콘텐츠 분야별 월평균 지출액(분야별 경험자 기준, USD)
CONTEXT = {
    "JP": {"gdpPerCapitaUsd2024": 32498, "monthlySpendUsd": {"total": 9.2, "fashion": 24.9, "beauty": 17.8},
           "pages": {"gdp": "75쪽 국가 개요", "spend": "81쪽 그림 2-2-4"}},
    "US": {"gdpPerCapitaUsd2024": 84590, "monthlySpendUsd": {"total": 33.1, "fashion": 47.9, "beauty": 42.9},
           "pages": {"gdp": "697쪽 국가 개요", "spend": "703쪽 그림 3-1-4"}},
    "PH": {"gdpPerCapitaUsd2024": 4079, "monthlySpendUsd": {"total": 10.1, "fashion": 20.2, "beauty": 19.0},
           "pages": {"gdp": "531쪽 국가 개요", "spend": "536쪽 그림 2-10-3"}},
    "CN": {"gdpPerCapitaUsd2024": 13313, "monthlySpendUsd": {"total": 26.3, "fashion": 69.4, "beauty": 63.7},
           "pages": {"gdp": "17쪽 국가 개요", "spend": "23쪽 그림 2-1-4"}},
}


def page_for(c, metric):
    if metric.startswith("reason."):
        return c["pages"]["reason"]
    if metric.startswith("intent."):
        return c["pages"]["intent"]
    if metric.endswith("Purchased"):
        return c["pages"]["purchased"]
    return c["pages"][metric]


out = {
    "source": {
        "title": "2026 해외한류실태조사(2025년 기준) 결과보고서 분석편",
        "org": "문화체육관광부·한국국제문화교류진흥원",
        "url": "https://www.archivecenter.net/hallyuresearch/archive/srch/ArchiveNewSrchView.do?i_id=153488",
        "checkedAt": "2026-11-26",
        "note": "페이지 이미지를 보고 옮긴 값. 쪽 번호는 인쇄 쪽(PDF 쪽 = 인쇄 쪽 + 5). 미국은 2026-11-26 추가. 중국은 대상 나라가 아님(옛 기준으로 옮긴 값, 참고용). 중국 의류 구매 의향 10대는 보고서에 '53'으로 표기돼 53.0으로 적음.",
    },
    "targetCountries": ["JP", "US", "PH"],
    "segments": [{"key": s, "label": SEG_KO[s]} for s in SEG],
    "countries": {},
}
for code, c in DATA.items():
    metrics = {}
    for k, vals in c["m"].items():
        assert len(vals) == len(SEG), (code, k)
        label, base = METRIC_INFO[k]
        metrics[k] = {"label": label, "base": base, "unit": "%", "page": page_for(c, k),
                      "values": dict(zip(SEG, vals))}
    out["countries"][code] = {
        "countryNameKo": c["countryNameKo"],
        "sampleSize": dict(zip(SEG, c["base"])),
        "reasonSampleSize": dict(zip(SEG, c["reasonBase"])),
        "context": CONTEXT[code],
        "metrics": metrics,
    }
json.dump(out, open(sys.argv[1], "w", encoding="utf-8"), ensure_ascii=False, indent=2)
